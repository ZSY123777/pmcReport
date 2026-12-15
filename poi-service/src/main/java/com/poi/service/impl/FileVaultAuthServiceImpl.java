package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.auth.FileVaultAuthAlignGate;
import com.poi.auth.PasswordHashes;
import com.poi.auth.PasswordPolicy;
import com.poi.auth.FileVaultLoginRateLimiter;
import com.poi.auth.FileVaultTokenRuntimeCache;
import com.poi.config.FileVaultAuthProperties;
import com.poi.entity.ExcelFile;
import com.poi.entity.FeishuOauthUser;
import com.poi.entity.FileVaultCategory;
import com.poi.entity.FileVaultCategoryAcl;
import com.poi.entity.FileVaultItem;
import com.poi.entity.FileVaultLoginLog;
import com.poi.entity.FileVaultToken;
import com.poi.entity.FileVaultUser;
import com.poi.entity.OutThPageAdmin;
import com.poi.entity.PortalUserRole;
import com.poi.mapper.ExcelFileMapper;
import com.poi.mapper.FeishuOauthUserMapper;
import com.poi.mapper.FileVaultCategoryAclMapper;
import com.poi.mapper.FileVaultCategoryMapper;
import com.poi.mapper.FileVaultItemMapper;
import com.poi.mapper.FileVaultLoginLogMapper;
import com.poi.mapper.FileVaultTokenMapper;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.mapper.OutThPageAdminMapper;
import com.poi.mapper.PortalUserRoleMapper;
import com.poi.outth.OutThRolePermissionService;
import com.poi.service.FileVaultAuthService;
import com.poi.service.PortalAccessService;
import com.poi.util.HttpRequestUtils;
import lombok.extern.slf4j.Slf4j;
import com.poi.feishu.FeishuLoginAlertService;
import com.poi.feishu.FeishuVaultNameMatch;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import javax.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

@Slf4j
@Service
public class FileVaultAuthServiceImpl implements FileVaultAuthService {

  private static final String TOKEN_STATUS_ACTIVE = "active";
  private static final String ACTION_LOGIN_SUCCESS = "login_success";
  private static final String ACTION_LOGIN_FAIL = "login_fail";
  private static final String ACTION_LOGOUT = "logout";
  private static final String ACTION_PASSWORD_CHANGE = "password_change";
  private static final String ACTION_PROFILE_CHANGE = "profile_change";
  private static final String ACTION_REGISTER = "register";
  private static final String ACTION_ADMIN_CREATE = "admin_create_user";
  private static final String ACTION_ADMIN_DISABLE = "admin_disable_user";
  private static final String ACTION_ADMIN_ENABLE = "admin_enable_user";
  private static final String ACTION_ADMIN_RESET_PWD = "admin_reset_password";
  private static final String ACTION_ADMIN_UPDATE = "admin_update_user";
  private static final String ACTION_ADMIN_REVOKE_TOKEN = "admin_revoke_token";
  private static final String ACTION_ALIGN = "align_replace";
  private static final String ACTION_FEISHU_AUTO_PROVISION = "feishu_auto_provision_user";

  @Autowired
  private FileVaultUserMapper userMapper;

  @Autowired
  private FileVaultTokenMapper tokenMapper;

  @Autowired
  private FileVaultLoginLogMapper loginLogMapper;

  @Autowired(required = false)
  @Lazy
  private FeishuLoginAlertService loginAlertService;

  @Autowired
  private FileVaultCategoryMapper categoryMapper;

  @Autowired
  private FileVaultItemMapper itemMapper;

  @Autowired
  private FileVaultCategoryAclMapper categoryAclMapper;

  @Autowired
  private OutThPageAdminMapper outThPageAdminMapper;

  @Autowired
  private ExcelFileMapper excelFileMapper;

  @Autowired
  private PortalUserRoleMapper portalUserRoleMapper;

  @Autowired
  private FileVaultTokenRuntimeCache tokenRuntimeCache;

  @Autowired
  private FileVaultAuthProperties authProperties;

  @Autowired
  private FileVaultLoginRateLimiter loginRateLimiter;

  @Autowired
  private FileVaultAuthAlignGate authAlignGate;

  @Autowired
  @Lazy
  private PortalAccessService portalAccessService;

  @Autowired
  @Lazy
  private OutThRolePermissionService outThRolePermissionService;

  @Autowired(required = false)
  private FeishuOauthUserMapper feishuOauthUserMapper;

  @PostConstruct
  @Override
  public void bootstrapAdminIfNeeded() {
    try {
      ensureSuperAdmin();
      upgradePlaintextPasswordsToBcrypt();
      warmUpTokenCache();
    } catch (Exception e) {
      log.warn("文件库账号初始化跳过（可能未执行 file_vault_prod_release.sql）：{}", e.getMessage());
    }
  }

  private void upgradePlaintextPasswordsToBcrypt() {
    List<FileVaultUser> users;
    try {
      users = userMapper.selectList(new LambdaQueryWrapper<FileVaultUser>());
    } catch (Exception e) {
      log.warn("升级明文密码跳过（读用户表失败）：{}", e.getMessage());
      return;
    }
    if (users == null || users.isEmpty()) {
      return;
    }
    int upgraded = 0;
    LocalDateTime now = LocalDateTime.now();
    for (FileVaultUser u : users) {
      if (u == null || u.getId() == null || !StringUtils.hasText(u.getPassword())) {
        continue;
      }
      if (PasswordHashes.isBcrypt(u.getPassword())) {
        continue;
      }
      String plain = u.getPassword();
      boolean weak = PasswordPolicy.validateMessage(plain) != null;
      try {
        int n = userMapper.update(null, new LambdaUpdateWrapper<FileVaultUser>()
            .eq(FileVaultUser::getId, u.getId())
            .set(FileVaultUser::getPassword, PasswordHashes.hash(plain))
            .set(FileVaultUser::getMustChangePassword, true)
            .set(FileVaultUser::getUpdatedAt, now));
        if (n > 0) {
          upgraded++;
          if (weak) {
            log.info("已升级用户 id={} 的密码存储格式", u.getId());
          }
        }
      } catch (Exception e) {
        log.warn("升级用户 id={} 明文密码失败：{}", u.getId(), e.getMessage());
      }
    }
    if (upgraded > 0) {
      log.info("文件库明文密码已升级为 BCrypt：{} 条", upgraded);
    }
  }

  /** 配置型超级管理员：从用户表移除（若仍有历史记录），密码只认配置文件 */
  private void ensureSuperAdmin() {
    String name = bootstrapUsername();
    if (!StringUtils.hasText(name)) {
      return;
    }
    FileVaultUser existing = userMapper.selectByUsername(name);
    if (existing == null) {
      return;
    }
    try {
      revokeTokensForUser(existing.getId());
      userMapper.deleteById(existing.getId());
      log.info("已从用户表移除配置型超级管理员：{}（请使用配置文件账号密码登录）", name);
    } catch (Exception e) {
      log.warn("移除用户表中的超级管理员失败（可手工删除）：{} - {}", name, e.getMessage());
    }
  }

  private String bootstrapUsername() {
    String u = authProperties.getBootstrapUsername();
    return StringUtils.hasText(u) ? u.trim() : "";
  }

  private String bootstrapPassword() {
    String p = authProperties.getBootstrapPassword();
    return p == null ? "" : p;
  }

  private boolean isBootstrapAdmin(String username) {
    String boot = bootstrapUsername();
    return StringUtils.hasText(boot) && StringUtils.hasText(username)
        && boot.equalsIgnoreCase(username.trim());
  }

  private void warmUpTokenCache() {
    try {
      List<FileVaultToken> active = tokenMapper.selectAllActive();
      tokenRuntimeCache.warmUp(active);
      log.info("文件库 token 运行时缓存已加载 {} 条", tokenRuntimeCache.size());
    } catch (Exception e) {
      log.warn("文件库 token 缓存预热失败：{}", e.getMessage());
    }
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> login(String username, String password, HttpServletRequest request) {
    String ip = HttpRequestUtils.clientIp(request);
    loginRateLimiter.checkAndRecord(ip);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    if (!StringUtils.hasText(username) && !StringUtils.hasText(password)) {
      writeLoginLog(null, username, ACTION_LOGIN_FAIL, false, null, ip, ua, uri, "姓名与密码均为空");
      throw new IllegalArgumentException("请填写姓名和密码");
    }
    if (!StringUtils.hasText(username)) {
      writeLoginLog(null, username, ACTION_LOGIN_FAIL, false, null, ip, ua, uri, "姓名为空");
      throw new IllegalArgumentException("请填写姓名");
    }
    if (!StringUtils.hasText(password)) {
      writeLoginLog(null, username.trim(), ACTION_LOGIN_FAIL, false, null, ip, ua, uri, "密码为空");
      throw new IllegalArgumentException("请填写密码");
    }

    String realName = username.trim();

    // 配置型超级管理员：不查用户表，只校验配置密码
    if (isBootstrapAdmin(realName)) {
      if (!StringUtils.hasText(bootstrapPassword()) || !Objects.equals(password, bootstrapPassword())) {
        writeLoginLog(null, realName, ACTION_LOGIN_FAIL, false, null, ip, ua, uri, "配置超管密码错误");
        throw new IllegalArgumentException("密码不正确，请检查后重试");
      }
      String bootPolicyMsg = PasswordPolicy.validateMessage(bootstrapPassword());
      if (bootPolicyMsg != null) {
        writeLoginLog(null, realName, ACTION_LOGIN_FAIL, false, null, ip, ua, uri, "配置超管密码不符合策略");
        throw new IllegalArgumentException("超级管理员密码不符合要求（" + bootPolicyMsg + "），请更新配置后重启");
      }
      LocalDateTime now = LocalDateTime.now();
      String token = UUID.randomUUID().toString().replace("-", "");
      FileVaultToken row = new FileVaultToken();
      row.setToken(token);
      row.setUserId(null);
      row.setUsername(bootstrapUsername());
      row.setStatus(TOKEN_STATUS_ACTIVE);
      row.setClientIp(ip);
      row.setUserAgent(ua);
      row.setLoginIp(ip);
      row.setLoginAt(now);
      row.setLastUsedAt(now);
      row.setUseCount(1);
      row.setCreatedAt(now);
      try {
        insertTokenRow(row);
      } catch (Exception e) {
        String detail = rootMessage(e);
        log.warn("配置超管写入 token 失败: {}", detail, e);
        throw new IllegalArgumentException(
            "配置超管登录失败：请确认已在 ProjMTR 执行 file_vault_config_admin.sql，"
                + "且 poi-service 为最新版本。详情: " + detail);
      }
      tokenRuntimeCache.putFromEntity(row);
      writeLoginLog(null, bootstrapUsername(), ACTION_LOGIN_SUCCESS, true, token, ip, ua, uri, "配置超管登录成功");
      return buildAuthResponse(bootstrapUsername(), token, now, ip);
    }

    FileVaultUser user = userMapper.selectByUsername(realName);
    if (user == null) {
      writeLoginLog(null, realName, ACTION_LOGIN_FAIL, false, null, ip, ua, uri, "用户不存在");
      throw new IllegalArgumentException("该姓名尚未注册，请先注册或联系管理员开通账号");
    }
    if (Boolean.FALSE.equals(user.getEnabled())) {
      writeLoginLog(user.getId(), realName, ACTION_LOGIN_FAIL, false, null, ip, ua, uri, "账号已禁用");
      throw new IllegalArgumentException("账号已禁用，请联系管理员恢复后再登录");
    }
    if (!PasswordHashes.matches(password, user.getPassword())) {
      writeLoginLog(user.getId(), realName, ACTION_LOGIN_FAIL, false, null, ip, ua, uri, "密码错误");
      throw new IllegalArgumentException("密码不正确，请检查后重试");
    }

    LocalDateTime now = LocalDateTime.now();
    String token = UUID.randomUUID().toString().replace("-", "");

    FileVaultToken row = new FileVaultToken();
    row.setToken(token);
    row.setUserId(user.getId());
    row.setUsername(user.getUsername());
    row.setStatus(TOKEN_STATUS_ACTIVE);
    row.setClientIp(ip);
    row.setUserAgent(ua);
    row.setLoginIp(ip);
    row.setLoginAt(now);
    row.setLastUsedAt(now);
    row.setUseCount(1);
    row.setCreatedAt(now);
    insertTokenRow(row);

    user.setLoginCount((user.getLoginCount() == null ? 0 : user.getLoginCount()) + 1);
    user.setLastLoginAt(now);
    user.setUpdatedAt(now);

    boolean plainStored = !PasswordHashes.isBcrypt(user.getPassword());
    boolean weakPassword = PasswordPolicy.validateMessage(password) != null;
    boolean mustChange = resolveMustChangePassword(user) || plainStored || weakPassword;
    if (plainStored) {
      user.setPassword(PasswordHashes.hash(password));
    }
    if (mustChange) {
      user.setMustChangePassword(true);
    }
    userMapper.update(null, new LambdaUpdateWrapper<FileVaultUser>()
        .eq(FileVaultUser::getId, user.getId())
        .set(FileVaultUser::getLoginCount, user.getLoginCount())
        .set(FileVaultUser::getLastLoginAt, user.getLastLoginAt())
        .set(FileVaultUser::getUpdatedAt, user.getUpdatedAt())
        .set(FileVaultUser::getPassword, user.getPassword())
        .set(FileVaultUser::getMustChangePassword, user.getMustChangePassword()));

    tokenRuntimeCache.putFromEntity(row);
    writeLoginLog(user.getId(), user.getUsername(), ACTION_LOGIN_SUCCESS, true, token, ip, ua, uri, "登录成功");

    return buildAuthResponse(user.getUsername(), token, now, ip, mustChange);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> issueSessionForUser(FileVaultUser user, HttpServletRequest request, String auditRemark) {
    return issueSessionForUser(user, request, auditRemark, true);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> issueSessionForUser(FileVaultUser user, HttpServletRequest request, String auditRemark,
                                                 boolean rejectIfDisabled) {
    if (user == null || user.getId() == null) {
      throw new IllegalArgumentException("用户无效");
    }
    if (rejectIfDisabled && Boolean.FALSE.equals(user.getEnabled())) {
      throw new IllegalArgumentException("账号已禁用，请联系管理员恢复后再登录");
    }
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();
    LocalDateTime now = LocalDateTime.now();
    String token = UUID.randomUUID().toString().replace("-", "");

    FileVaultToken row = new FileVaultToken();
    row.setToken(token);
    row.setUserId(user.getId());
    row.setUsername(user.getUsername());
    row.setStatus(TOKEN_STATUS_ACTIVE);
    row.setClientIp(ip);
    row.setUserAgent(ua);
    row.setLoginIp(ip);
    row.setLoginAt(now);
    row.setLastUsedAt(now);
    row.setUseCount(1);
    row.setCreatedAt(now);
    insertTokenRow(row);

    int nextCount = (user.getLoginCount() == null ? 0 : user.getLoginCount()) + 1;
    userMapper.update(null, new LambdaUpdateWrapper<FileVaultUser>()
        .eq(FileVaultUser::getId, user.getId())
        .set(FileVaultUser::getLoginCount, nextCount)
        .set(FileVaultUser::getLastLoginAt, now)
        .set(FileVaultUser::getUpdatedAt, now)
        .set(FileVaultUser::getMustChangePassword, false));

    tokenRuntimeCache.putFromEntity(row);
    String remark = StringUtils.hasText(auditRemark) ? auditRemark.trim() : "外部身份登录成功";
    writeLoginLog(user.getId(), user.getUsername(), ACTION_LOGIN_SUCCESS, true, token, ip, ua, uri, remark);
    return buildAuthResponse(user.getUsername(), token, now, ip, false);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> issueSessionForUnboundIdentity(String username, HttpServletRequest request, String auditRemark) {
    if (!StringUtils.hasText(username)) {
      throw new IllegalArgumentException("无法识别登录身份");
    }
    String name = username.trim();
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();
    LocalDateTime now = LocalDateTime.now();
    String token = UUID.randomUUID().toString().replace("-", "");

    FileVaultToken row = new FileVaultToken();
    row.setToken(token);
    row.setUserId(null);
    row.setUsername(name);
    row.setStatus(TOKEN_STATUS_ACTIVE);
    row.setClientIp(ip);
    row.setUserAgent(ua);
    row.setLoginIp(ip);
    row.setLoginAt(now);
    row.setLastUsedAt(now);
    row.setUseCount(1);
    row.setCreatedAt(now);
    try {
      insertTokenRow(row);
    } catch (Exception e) {
      throw new IllegalArgumentException("未匹配用户登录失败：登录记录需允许 user_id 为空");
    }
    tokenRuntimeCache.putFromEntity(row);
    String remark = StringUtils.hasText(auditRemark) ? auditRemark.trim() : "飞书登录未匹配系统用户";
    writeLoginLog(null, name, ACTION_LOGIN_SUCCESS, true, token, ip, ua, uri, remark);
    return buildAuthResponse(name, token, now, ip, false);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public FileVaultUser provisionVaultUserFromFeishu(FeishuOauthUser profile, HttpServletRequest request) {
    if (profile == null) {
      return null;
    }
    String chosen = null;
    for (String candidate : FeishuVaultNameMatch.provisionUsernameCandidates(profile)) {
      if (!StringUtils.hasText(candidate)) {
        continue;
      }
      String name = candidate.trim();
      if (isReservedUsername(name)) {
        continue;
      }
      FileVaultUser existing = userMapper.selectByUsername(name);
      if (existing != null) {
        log.info("飞书自动建号：登录名「{}」已存在，绑定到该账号", existing.getUsername());
        return existing;
      }
      chosen = name;
      break;
    }
    if (chosen == null) {
      log.warn("飞书自动建号失败：无可用登录名 open_id={} name={}", profile.getOpenId(), profile.getName());
      return null;
    }
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();
    LocalDateTime now = LocalDateTime.now();
    FileVaultUser user = new FileVaultUser();
    user.setUsername(chosen);
    user.setPassword(PasswordHashes.hash(UUID.randomUUID().toString()));
    user.setMustChangePassword(false);
    user.setEnabled(true);
    String display = FeishuVaultNameMatch.canonicalName(profile.getName());
    user.setRemark(StringUtils.hasText(display)
        ? "飞书首次登录自动创建（" + display + "）"
        : "飞书首次登录自动创建");
    user.setLoginCount(0);
    user.setCreatedAt(now);
    user.setUpdatedAt(now);
    userMapper.insert(user);
    log.info("飞书自动建号：「{}」id={} open_id尾={}", chosen, user.getId(), tailOpenId(profile.getOpenId()));
    writeLoginLog(user.getId(), user.getUsername(), ACTION_FEISHU_AUTO_PROVISION, true, null, ip, ua, uri,
        "飞书首次登录自动创建系统账号");
    return user;
  }

  private static String tailOpenId(String openId) {
    if (!StringUtils.hasText(openId)) {
      return "";
    }
    String t = openId.trim();
    return t.length() <= 8 ? t : t.substring(t.length() - 8);
  }

  @Override
  @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
  public void recordLoginFailure(String username, HttpServletRequest request, String message) {
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();
    String msg = message == null ? "" : message.trim();
    if (msg.length() > 400) {
      msg = msg.substring(0, 400);
    }
    String name = StringUtils.hasText(username) ? username.trim() : null;
    writeLoginLog(null, name, ACTION_LOGIN_FAIL, false, null, ip, ua, uri, msg);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> register(String username, String password, HttpServletRequest request) {
    if (!authProperties.isRegisterEnabled()) {
      throw new IllegalArgumentException("当前未开放自助注册，请联系管理员");
    }
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    if (!StringUtils.hasText(username) && !StringUtils.hasText(password)) {
      throw new IllegalArgumentException("请填写姓名和密码");
    }
    if (!StringUtils.hasText(username)) {
      throw new IllegalArgumentException("请填写姓名");
    }
    if (!StringUtils.hasText(password)) {
      throw new IllegalArgumentException("请填写密码");
    }
    String realName = username.trim();
    if (!StringUtils.hasText(realName)) {
      throw new IllegalArgumentException("请填写姓名");
    }
    if (isReservedUsername(realName)) {
      throw new IllegalArgumentException("该姓名不可注册（系统保留），请换一个");
    }
    PasswordPolicy.validateOrThrow(password);
    if (userMapper.selectByUsername(realName) != null) {
      writeLoginLog(null, realName, ACTION_REGISTER, false, null, ip, ua, uri, "姓名已存在");
      throw new IllegalArgumentException("该姓名已被注册，请直接登录或更换姓名");
    }

    LocalDateTime now = LocalDateTime.now();
    FileVaultUser user = new FileVaultUser();
    user.setUsername(realName);
    user.setPassword(PasswordHashes.hash(password));
    user.setMustChangePassword(false);
    user.setEnabled(true);
    user.setLoginCount(0);
    user.setCreatedAt(now);
    user.setUpdatedAt(now);
    userMapper.insert(user);

    String token = UUID.randomUUID().toString().replace("-", "");
    FileVaultToken row = new FileVaultToken();
    row.setToken(token);
    row.setUserId(user.getId());
    row.setUsername(user.getUsername());
    row.setStatus(TOKEN_STATUS_ACTIVE);
    row.setClientIp(ip);
    row.setUserAgent(ua);
    row.setLoginIp(ip);
    row.setLoginAt(now);
    row.setLastUsedAt(now);
    row.setUseCount(1);
    row.setCreatedAt(now);
    insertTokenRow(row);

    user.setLoginCount(1);
    user.setLastLoginAt(now);
    userMapper.updateById(user);

    tokenRuntimeCache.putFromEntity(row);
    writeLoginLog(user.getId(), user.getUsername(), ACTION_REGISTER, true, token, ip, ua, uri, "注册成功");

    return buildAuthResponse(user.getUsername(), token, now, ip);
  }

  private Map<String, Object> buildAuthResponse(String username, String token, LocalDateTime loginAt, String ip) {
    return buildAuthResponse(username, token, loginAt, ip, false);
  }

  private Map<String, Object> buildAuthResponse(String username, String token, LocalDateTime loginAt, String ip,
                                              boolean mustChangePassword) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("token", token);
    out.put("username", username);
    out.put("loginAt", loginAt.toString());
    out.put("loginIp", ip);
    out.put("isManager", isManager(username));
    out.put("mustChangePassword", mustChangePassword);
    // 与飞书登录 /me 一致：会话带出门户角色与可见页面
    if (StringUtils.hasText(username) && portalAccessService != null) {
      try {
        Map<String, Object> access = portalAccessService.sessionAccessSummary(username.trim());
        if (access != null) {
          out.put("pageKeys", access.get("pageKeys"));
          out.put("roleIds", access.get("roleIds"));
          out.put("roleNames", access.get("roleNames"));
          out.put("accessMode", access.get("mode"));
          if (access.get("roleLabel") != null) {
            out.put("roleLabel", access.get("roleLabel"));
          }
        }
      } catch (Exception e) {
        log.warn("登录附带门户角色失败 user={}: {}", username, e.getMessage());
      }
    }
    if (!out.containsKey("roleLabel")) {
      out.put("roleLabel", Boolean.TRUE.equals(out.get("isManager")) ? "超级管理员" : "普通用户");
    }
    attachFeishuProfileFields(out, username, null);
    return out;
  }

  private boolean resolveMustChangePassword(FileVaultUser user) {
    if (user == null) {
      return false;
    }
    if (Boolean.TRUE.equals(user.getMustChangePassword())) {
      return true;
    }
    return !PasswordHashes.isBcrypt(user.getPassword());
  }

  @Override
  public boolean isManager(String username) {
    if (!StringUtils.hasText(username)) {
      return false;
    }
    String name = username.trim();
    if (isBootstrapAdmin(name)) {
      return true;
    }
    if (authProperties.getManagerUsernames() == null) {
      return false;
    }
    return authProperties.getManagerUsernames().stream()
        .filter(StringUtils::hasText)
        .anyMatch(m -> m.trim().equalsIgnoreCase(name));
  }

  @Override
  public boolean isHiddenFromAclPicker(String username) {
    // 超级管理员账号对外不可见（选人/名单都不露出）
    return isManager(username);
  }

  private boolean isReservedUsername(String username) {
    if (!StringUtils.hasText(username)) {
      return false;
    }
    String name = username.trim();
    if (isBootstrapAdmin(name)) {
      return true;
    }
    return authProperties.getManagerUsernames() != null
        && authProperties.getManagerUsernames().stream()
        .filter(StringUtils::hasText)
        .anyMatch(m -> m.trim().equalsIgnoreCase(name));
  }

  @Override
  public Map<String, Object> currentUser(String token) {
    FileVaultToken row = requireToken(token);
    Map<String, Object> out = new LinkedHashMap<>();

    if (row.getUserId() != null) {
      FileVaultUser user = userMapper.selectById(row.getUserId());
      if (user != null) {
        out.putAll(toUserView(user));
        out.put("mustChangePassword", resolveMustChangePassword(user));
      }
    }

    if (!out.containsKey("username")) {
      out.put("username", row.getUsername());
      out.put("isManager", isManager(row.getUsername()));
      out.put("mustChangePassword", false);
      out.put("enabled", true);
      out.put("remark", isBootstrapAdmin(row.getUsername()) ? "配置型超级管理员" : null);
      out.put("loginCount", row.getUseCount());
      out.put("lastLoginAt", row.getLoginAt() != null ? row.getLoginAt().toString() : null);
      out.put("createdAt", null);
    } else if (!out.containsKey("isManager")) {
      out.put("isManager", isManager(row.getUsername()));
    }

    out.put("loginAt", row.getLoginAt() != null ? row.getLoginAt().toString() : null);
    out.put("lastUsedAt", row.getLastUsedAt() != null ? row.getLastUsedAt().toString() : null);
    out.put("useCount", row.getUseCount());
    // 兼容前端：无库内 lastLoginAt 时回退 token 登录时间
    if (out.get("lastLoginAt") == null && row.getLoginAt() != null) {
      out.put("lastLoginAt", row.getLoginAt().toString());
    }
    if (out.get("loginCount") == null && row.getUseCount() != null) {
      out.put("loginCount", row.getUseCount());
    }
    // 门户角色 / 可见页面（飞书登录与密码登录统一）
    String uname = out.get("username") == null ? null : String.valueOf(out.get("username"));
    if (StringUtils.hasText(uname) && portalAccessService != null) {
      try {
        Map<String, Object> access = portalAccessService.sessionAccessSummary(uname.trim());
        if (access != null) {
          out.put("pageKeys", access.get("pageKeys"));
          out.put("roleIds", access.get("roleIds"));
          out.put("roleNames", access.get("roleNames"));
          out.put("accessMode", access.get("mode"));
          if (access.get("roleLabel") != null) {
            out.put("roleLabel", access.get("roleLabel"));
          }
        }
      } catch (Exception e) {
        log.warn("读取门户角色失败 user={}: {}", uname, e.getMessage());
      }
    }
    Long vaultUserId = null;
    Object idObj = out.get("id");
    if (idObj instanceof Number) {
      vaultUserId = ((Number) idObj).longValue();
    } else if (row.getUserId() != null) {
      vaultUserId = row.getUserId();
    }
    attachFeishuProfileFields(out, uname, vaultUserId);
    return out;
  }

  /**
   * 从飞书授权档案附带头像等展示字段（飞书登录已写入 feishu_oauth_user）。
   */
  private void attachFeishuProfileFields(Map<String, Object> out, String username, Long vaultUserId) {
    if (out == null || feishuOauthUserMapper == null) {
      return;
    }
    if (out.containsKey("avatarUrl") && StringUtils.hasText(String.valueOf(out.get("avatarUrl")))) {
      return;
    }
    try {
      FeishuOauthUser profile = null;
      Long resolvedVaultId = vaultUserId;
      FileVaultUser vault = null;
      if (resolvedVaultId != null) {
        vault = userMapper.selectById(resolvedVaultId);
      } else if (StringUtils.hasText(username)) {
        vault = userMapper.selectByUsername(username.trim());
        if (vault != null) {
          resolvedVaultId = vault.getId();
        }
      }
      if (resolvedVaultId != null) {
        profile = feishuOauthUserMapper.selectByVaultUserId(resolvedVaultId);
      }
      if (profile == null && vault != null && StringUtils.hasText(vault.getUserid())) {
        profile = feishuOauthUserMapper.selectByOpenId(vault.getUserid().trim());
      }
      if (profile == null && StringUtils.hasText(username)) {
        profile = feishuOauthUserMapper.selectByOpenId(username.trim());
      }
      if (profile == null) {
        return;
      }
      if (StringUtils.hasText(profile.getAvatarUrl())) {
        out.put("avatarUrl", profile.getAvatarUrl().trim());
      }
      if (!out.containsKey("displayName") && StringUtils.hasText(profile.getName())) {
        out.put("displayName", profile.getName().trim());
      }
      if (!out.containsKey("feishuOpenId") && StringUtils.hasText(profile.getOpenId())) {
        out.put("feishuOpenId", profile.getOpenId().trim());
      }
    } catch (Exception e) {
      log.warn("附带飞书头像失败 user={}: {}", username, e.getMessage());
    }
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void logout(String token, HttpServletRequest request) {
    if (!StringUtils.hasText(token)) {
      return;
    }
    String trimmed = token.trim();
    FileVaultToken row = tokenMapper.selectActiveByToken(trimmed);
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    if (row != null) {
      authAlignGate.ack(row.getUsername());
      writeLoginLog(row.getUserId(), row.getUsername(), ACTION_LOGOUT, true, trimmed, ip, ua, uri, "主动退出并对齐会话");
      if (row.getUserId() != null) {
        revokeTokensForUser(row.getUserId());
      } else if (StringUtils.hasText(row.getUsername())) {
        revokeTokensForUsername(row.getUsername());
      } else {
        revokeTokenEntity(row);
      }
      return;
    }
    tokenRuntimeCache.remove(trimmed);
  }

  @Override
  public String validateToken(String token, HttpServletRequest request) {
    if (!StringUtils.hasText(token)) {
      return null;
    }
    String trimmed = token.trim();

    FileVaultTokenRuntimeCache.CachedToken cached = tokenRuntimeCache.get(trimmed);
    if (cached != null) {
      if (isCachedTokenExpired(cached)) {
        revokeCachedToken(trimmed, cached);
        return null;
      }
      FileVaultTokenRuntimeCache.CachedToken touched = tokenRuntimeCache.touch(trimmed);
      if (touched != null && touched.getTokenId() != null) {
        tokenMapper.updateUsage(touched.getTokenId(), touched.getLastUsedAt(), touched.getUseCount());
      }
      return cached.getUsername();
    }

    FileVaultToken row = tokenMapper.selectByToken(trimmed);
    if (row == null) {
      return null;
    }
    if (isReplacedWithinGrace(row)) {
      return row.getUsername();
    }
    if (!TOKEN_STATUS_ACTIVE.equalsIgnoreCase(String.valueOf(row.getStatus()))) {
      return null;
    }
    if (isTokenExpired(row)) {
      revokeTokenEntity(row);
      return null;
    }

    LocalDateTime now = LocalDateTime.now();
    int useCount = (row.getUseCount() == null ? 0 : row.getUseCount()) + 1;
    row.setLastUsedAt(now);
    row.setUseCount(useCount);
    tokenMapper.updateUsage(row.getId(), now, useCount);
    tokenRuntimeCache.putFromEntity(row);
    tokenRuntimeCache.touch(trimmed);
    return row.getUsername();
  }

  @Override
  public int tokenTtlDays() {
    int days = authProperties.getTokenTtlDays();
    return days > 0 ? days : 30;
  }

  @Override
  public Map<String, Object> pageManagedTokens(String username, String status, int page, int size) {
    int pageNo = Math.max(page, 1);
    int pageSize = Math.min(Math.max(size, 1), 100);
    LambdaQueryWrapper<FileVaultToken> qw = new LambdaQueryWrapper<>();
    if (StringUtils.hasText(username)) {
      qw.like(FileVaultToken::getUsername, username.trim());
    }
    String st = status == null ? "" : status.trim();
    if (StringUtils.hasText(st) && !"all".equalsIgnoreCase(st)) {
      qw.eq(FileVaultToken::getStatus, st);
    }
    qw.orderByDesc(FileVaultToken::getId);
    Page<FileVaultToken> result = tokenMapper.selectPage(new Page<>(pageNo, pageSize), qw);
    List<Map<String, Object>> list = new ArrayList<>();
    if (result.getRecords() != null) {
      for (FileVaultToken row : result.getRecords()) {
        list.add(toTokenView(row));
      }
    }
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("list", list);
    out.put("total", result.getTotal());
    out.put("page", pageNo);
    out.put("size", pageSize);
    out.put("totalTruncated", false);
    return out;
  }

  @Override
  public long countActiveTokens() {
    Long n = tokenMapper.selectCount(new LambdaQueryWrapper<FileVaultToken>()
        .eq(FileVaultToken::getStatus, TOKEN_STATUS_ACTIVE));
    return n == null ? 0L : n;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void revokeManagedToken(Long id, String actor, HttpServletRequest request) {
    if (id == null) {
      throw new IllegalArgumentException("请指定要吊销的登录");
    }
    FileVaultToken row = tokenMapper.selectById(id);
    if (row == null) {
      throw new IllegalArgumentException("登录记录不存在");
    }
    if (!TOKEN_STATUS_ACTIVE.equalsIgnoreCase(String.valueOf(row.getStatus()))) {
      throw new IllegalArgumentException("这条登录已经不是有效状态");
    }
    row.setStatus("revoked");
    tokenMapper.updateById(row);
    if (StringUtils.hasText(row.getToken())) {
      tokenRuntimeCache.remove(row.getToken());
    }
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();
    writeLoginLog(row.getUserId(), row.getUsername(), ACTION_ADMIN_REVOKE_TOKEN, true, row.getToken(),
        ip, ua, uri, "系统记录中心吊销登录，操作人 " + (actor == null ? "" : actor.trim()));
  }

  private Map<String, Object> toTokenView(FileVaultToken row) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", row.getId());
    m.put("userId", row.getUserId());
    m.put("username", row.getUsername());
    m.put("status", row.getStatus());
    m.put("clientIp", row.getClientIp());
    m.put("loginIp", row.getLoginIp());
    m.put("loginAt", row.getLoginAt() == null ? null : row.getLoginAt().toString().replace('T', ' '));
    m.put("lastUsedAt", row.getLastUsedAt() == null ? null : row.getLastUsedAt().toString().replace('T', ' '));
    m.put("alignedAt", row.getAlignedAt() == null ? null : row.getAlignedAt().toString().replace('T', ' '));
    m.put("useCount", row.getUseCount());
    m.put("createdAt", row.getCreatedAt() == null ? null : row.getCreatedAt().toString().replace('T', ' '));
    return m;
  }

  @Override
  public void markAuthAlignDirty(String username) {
    authAlignGate.markDirty(username);
  }

  @Override
  public boolean isAuthAlignDirty(String username) {
    return authAlignGate.isDirty(username);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> alignSession(String token, String reason, HttpServletRequest request) {
    if ("logout".equalsIgnoreCase(reason == null ? "" : reason.trim())) {
      logout(token, request);
      Map<String, Object> out = new LinkedHashMap<>();
      out.put("loggedOut", true);
      out.put("changed", false);
      out.put("replaced", false);
      return out;
    }
    if (!StringUtils.hasText(token)) {
      throw new IllegalArgumentException("未登录");
    }
    String trimmed = token.trim();
    FileVaultToken row = tokenMapper.selectByToken(trimmed);
    if (row == null) {
      tokenRuntimeCache.remove(trimmed);
      throw new IllegalArgumentException("登录已失效，请重新登录");
    }
    if (isReplacedWithinGrace(row)) {
      FileVaultToken active = latestActiveToken(row);
      if (active == null) {
        throw new IllegalArgumentException("登录已失效，请重新登录");
      }
      AlignSnapshot activeSnap = buildAlignSnapshot(active);
      authAlignGate.ack(activeSnap.username);
      return alignView(active, activeSnap, true, true);
    }
    if (!TOKEN_STATUS_ACTIVE.equalsIgnoreCase(String.valueOf(row.getStatus()))) {
      tokenRuntimeCache.remove(trimmed);
      throw new IllegalArgumentException("登录已失效，请重新登录");
    }
    if (isTokenExpired(row)) {
      revokeTokenEntity(row);
      throw new IllegalArgumentException("登录已过期，请重新登录");
    }

    AlignSnapshot snapshot = buildAlignSnapshot(row);
    if (!snapshot.enabled) {
      if (row.getUserId() != null) {
        revokeTokensForUser(row.getUserId());
      } else {
        revokeTokenEntity(row);
      }
      throw new IllegalArgumentException("账号已禁用，请重新登录");
    }

    boolean hadDigest = StringUtils.hasText(row.getAlignDigest());
    boolean differs = hadDigest && !snapshot.digest.equals(row.getAlignDigest());
    LocalDateTime now = LocalDateTime.now();
    if (!differs) {
      row.setUsername(snapshot.username);
      row.setAlignDigest(snapshot.digest);
      row.setAlignedAt(now);
      persistAlign(row);
      authAlignGate.ack(snapshot.username);
      return alignView(row, snapshot, false, false);
    }

    FileVaultToken issued = issueReplacementToken(row, snapshot, now, request);
    markTokenReplaced(row, now);
    authAlignGate.ack(snapshot.username);
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();
    writeLoginLog(issued.getUserId(), issued.getUsername(), ACTION_ALIGN, true, issued.getToken(), ip, ua, uri,
        "会话对齐已换发 token，页面权限已更新");
    log.info("会话对齐已换发 token user={}", issued.getUsername());
    return alignView(issued, snapshot, true, true);
  }

  @Override
  public String preferActiveToken(String presentedToken) {
    if (!StringUtils.hasText(presentedToken)) {
      return presentedToken;
    }
    String trimmed = presentedToken.trim();
    FileVaultToken row = tokenMapper.selectByToken(trimmed);
    if (row == null || !isReplacedWithinGrace(row)) {
      return trimmed;
    }
    FileVaultToken active = latestActiveToken(row);
    if (active != null && StringUtils.hasText(active.getToken())) {
      return active.getToken().trim();
    }
    return trimmed;
  }

  private void retargetActiveTokens(Long userId, String newUsername) {
    if (userId == null || !StringUtils.hasText(newUsername)) {
      return;
    }
    LambdaQueryWrapper<FileVaultToken> qw = new LambdaQueryWrapper<>();
    qw.eq(FileVaultToken::getUserId, userId).eq(FileVaultToken::getStatus, TOKEN_STATUS_ACTIVE);
    List<FileVaultToken> tokens = tokenMapper.selectList(qw);
    String name = newUsername.trim();
    if (tokens != null) {
      for (FileVaultToken t : tokens) {
        if (t == null || !StringUtils.hasText(t.getToken())) {
          continue;
        }
        t.setUsername(name);
        tokenMapper.updateById(t);
        tokenRuntimeCache.putFromEntity(t);
      }
    }
    markAuthAlignDirty(name);
  }

  private FileVaultToken issueReplacementToken(FileVaultToken previous, AlignSnapshot snapshot,
                                               LocalDateTime now, HttpServletRequest request) {
    FileVaultToken row = new FileVaultToken();
    row.setToken(UUID.randomUUID().toString().replace("-", ""));
    row.setUserId(previous.getUserId());
    row.setUsername(snapshot.username);
    row.setStatus(TOKEN_STATUS_ACTIVE);
    row.setClientIp(HttpRequestUtils.clientIp(request));
    row.setUserAgent(HttpRequestUtils.userAgent(request));
    row.setLoginIp(previous.getLoginIp());
    row.setLoginAt(previous.getLoginAt() != null ? previous.getLoginAt() : now);
    row.setLastUsedAt(now);
    row.setUseCount(previous.getUseCount() == null ? 1 : previous.getUseCount());
    row.setCreatedAt(now);
    row.setAlignDigest(snapshot.digest);
    row.setAlignedAt(now);
    insertTokenRow(row);
    tokenRuntimeCache.putFromEntity(row);
    return row;
  }

  private void persistAlign(FileVaultToken row) {
    try {
      tokenMapper.updateById(row);
      tokenRuntimeCache.putFromEntity(row);
    } catch (Exception e) {
      log.warn("写入 token 对齐摘要失败：{}", e.getMessage());
      tokenRuntimeCache.putFromEntity(row);
    }
  }

  private Map<String, Object> alignView(FileVaultToken row, AlignSnapshot snapshot, boolean changed, boolean replaced) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("loggedOut", false);
    out.put("changed", changed);
    out.put("replaced", replaced);
    out.put("token", row.getToken());
    out.put("username", snapshot.username);
    out.put("isManager", snapshot.manager);
    out.put("enabled", snapshot.enabled);
    out.put("remark", snapshot.remark);
    out.put("pageKeys", snapshot.pageKeys);
    return out;
  }

  private AlignSnapshot buildAlignSnapshot(FileVaultToken row) {
    AlignSnapshot snap = new AlignSnapshot();
    snap.enabled = true;
    snap.remark = "";
    if (row.getUserId() != null) {
      FileVaultUser user = userMapper.selectById(row.getUserId());
      if (user == null || Boolean.FALSE.equals(user.getEnabled())) {
        snap.enabled = false;
        snap.username = user == null ? String.valueOf(row.getUsername()) : user.getUsername();
      } else {
        snap.username = user.getUsername();
        snap.remark = user.getRemark() == null ? "" : user.getRemark().trim();
      }
    } else {
      // 未绑定会话：飞书昵称可能带 ★ 等装饰（★李敏），这里对齐到系统本名，
      // 否则按带星姓名查不到人，pageKeys 为空 → 主菜单全黑，只能等重新登录。
      snap.username = resolveUnboundVaultUsername(row.getUsername());
    }
    if (!StringUtils.hasText(snap.username)) {
      snap.username = "";
    } else {
      snap.username = snap.username.trim();
    }
    snap.manager = isManager(snap.username);
    snap.pageKeys = new ArrayList<>();
    if (snap.enabled) {
      try {
        Map<String, Object> visible = portalAccessService.myVisiblePages(snap.username);
        Object keys = visible == null ? null : visible.get("pageKeys");
        if (keys instanceof List) {
          for (Object k : (List<?>) keys) {
            if (k != null && StringUtils.hasText(String.valueOf(k))) {
              snap.pageKeys.add(String.valueOf(k).trim());
            }
          }
        }
      } catch (Exception e) {
        log.warn("对齐时读取页面权限失败 user={}：{}", snap.username, e.getMessage());
      }
      Collections.sort(snap.pageKeys);
    }
    snap.outTh = loadOutThFlags(snap.username, snap.enabled);
    snap.digest = sha256(canonicalAlign(snap));
    return snap;
  }

  /**
   * 未绑定会话（token.user_id 为空）的姓名归一到系统账号。
   * <p>飞书授权登录未对上系统用户时会按飞书昵称签发无角色会话；昵称可能带 ★ 等装饰
   * （如 {@code ★李敏}）。这里按去掉装饰后的本名重新找人，找到就换成系统登录名，
   * 让权限、菜单、外发泰国角色都按真实账号解析；找不到则保持原名（仍是无角色会话）。</p>
   */
  private String resolveUnboundVaultUsername(String rawUsername) {
    if (!StringUtils.hasText(rawUsername)) {
      return rawUsername;
    }
    String name = rawUsername.trim();
    try {
      FileVaultUser hit = FeishuVaultNameMatch.findVaultUserByFeishuName(userMapper, name);
      if (hit != null && StringUtils.hasText(hit.getUsername())
          && !hit.getUsername().trim().equals(name)) {
        log.info("未绑定会话姓名归一：「{}」 → 系统账号「{}」", name, hit.getUsername());
        return hit.getUsername().trim();
      }
    } catch (Exception e) {
      log.warn("未绑定会话姓名归一失败 name={}: {}", name, e.getMessage());
    }
    return name;
  }

  private String loadOutThFlags(String username, boolean enabled) {
    if (!enabled || !StringUtils.hasText(username) || outThRolePermissionService == null) {
      return "";
    }
    try {
      Map<String, Boolean> flags = outThRolePermissionService.permissionsForUser(username);
      if (flags == null || flags.isEmpty()) {
        return "";
      }
      TreeMap<String, Boolean> sorted = new TreeMap<>();
      for (Map.Entry<String, Boolean> e : flags.entrySet()) {
        if (e.getKey() != null) {
          sorted.put(e.getKey(), Boolean.TRUE.equals(e.getValue()));
        }
      }
      StringBuilder sb = new StringBuilder();
      for (Map.Entry<String, Boolean> e : sorted.entrySet()) {
        if (sb.length() > 0) {
          sb.append(',');
        }
        sb.append(e.getKey()).append('=').append(e.getValue() ? '1' : '0');
      }
      return sb.toString();
    } catch (Exception e) {
      log.warn("对齐时读取外发泰国权限失败 user={}：{}", username, e.getMessage());
      return "";
    }
  }

  private static String canonicalAlign(AlignSnapshot snap) {
    return "v1\n"
        + "username=" + snap.username + '\n'
        + "enabled=" + snap.enabled + '\n'
        + "remark=" + snap.remark + '\n'
        + "manager=" + snap.manager + '\n'
        + "pages=" + String.join(",", snap.pageKeys) + '\n'
        + "outth=" + snap.outTh;
  }

  private static String sha256(String raw) {
    try {
      MessageDigest md = MessageDigest.getInstance("SHA-256");
      byte[] dig = md.digest(String.valueOf(raw).getBytes(StandardCharsets.UTF_8));
      StringBuilder sb = new StringBuilder(dig.length * 2);
      for (byte b : dig) {
        sb.append(String.format("%02x", b));
      }
      return sb.toString();
    } catch (Exception e) {
      return Integer.toHexString(String.valueOf(raw).hashCode());
    }
  }

  private static final class AlignSnapshot {
    private String username;
    private boolean enabled;
    private boolean manager;
    private String remark;
    private List<String> pageKeys;
    private String outTh;
    private String digest;
  }

  private boolean isTokenExpired(FileVaultToken row) {
    if (row == null) {
      return true;
    }
    return isSessionExpired(row.getAlignedAt(), row.getLoginAt() != null ? row.getLoginAt() : row.getCreatedAt());
  }

  private boolean isCachedTokenExpired(FileVaultTokenRuntimeCache.CachedToken cached) {
    if (cached == null) {
      return true;
    }
    return isSessionExpired(cached.getAlignedAt(), cached.getLoginAt());
  }

  private static final int REPLACED_TOKEN_GRACE_MINUTES = 3;

  /** 刚换发的旧 token 在短时间内仍可认出登录，避免进行中的请求把人打回飞书。 */
  private boolean isReplacedWithinGrace(FileVaultToken row) {
    if (row == null || !"replaced".equalsIgnoreCase(String.valueOf(row.getStatus()))) {
      return false;
    }
    LocalDateTime at = row.getAlignedAt() != null ? row.getAlignedAt() : row.getLastUsedAt();
    if (at == null) {
      return false;
    }
    return at.plusMinutes(REPLACED_TOKEN_GRACE_MINUTES).isAfter(LocalDateTime.now());
  }

  private FileVaultToken latestActiveToken(FileVaultToken replaced) {
    if (replaced == null) {
      return null;
    }
    if (replaced.getUserId() != null) {
      return tokenMapper.selectLatestActiveByUserId(replaced.getUserId());
    }
    if (StringUtils.hasText(replaced.getUsername())) {
      return tokenMapper.selectLatestActiveByUsername(replaced.getUsername().trim());
    }
    return null;
  }

  private void markTokenReplaced(FileVaultToken row, LocalDateTime now) {
    if (row == null) {
      return;
    }
    row.setStatus("replaced");
    row.setAlignedAt(now);
    tokenMapper.updateById(row);
    if (StringUtils.hasText(row.getToken())) {
      tokenRuntimeCache.remove(row.getToken());
    }
  }

  /** 对齐成功后续期；还没对齐过的，仍从登录时间起算 */
  private boolean isSessionExpired(LocalDateTime alignedAt, LocalDateTime loginAt) {
    LocalDateTime base = alignedAt != null ? alignedAt : loginAt;
    if (base == null) {
      return false;
    }
    return base.plusDays(tokenTtlDays()).isBefore(LocalDateTime.now());
  }

  private void revokeCachedToken(String token, FileVaultTokenRuntimeCache.CachedToken cached) {
    tokenRuntimeCache.remove(token);
    if (cached != null && cached.getTokenId() != null) {
      FileVaultToken row = tokenMapper.selectById(cached.getTokenId());
      if (row != null && TOKEN_STATUS_ACTIVE.equalsIgnoreCase(String.valueOf(row.getStatus()))) {
        revokeTokenEntity(row);
      }
    }
  }

  private void revokeTokenEntity(FileVaultToken row) {
    if (row == null) {
      return;
    }
    row.setStatus("expired");
    tokenMapper.updateById(row);
    if (StringUtils.hasText(row.getToken())) {
      tokenRuntimeCache.remove(row.getToken());
    }
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void changePassword(String token, String oldPassword, String newPassword, HttpServletRequest request) {
    Map<String, Object> result = changeProfile(token, null, oldPassword, newPassword, request);
    if (!Boolean.TRUE.equals(result.get("passwordChanged"))) {
      throw new IllegalArgumentException("请填写原密码和新密码");
    }
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> changeProfile(String token, String username, String oldPassword, String newPassword,
                                           HttpServletRequest request) {
    FileVaultToken tokenRow = requireToken(token);
    if (isBootstrapAdmin(tokenRow.getUsername())) {
      throw new IllegalArgumentException("配置型超级管理员请修改配置文件中的账号信息（file-vault.auth.bootstrap-*）");
    }
    FileVaultUser user = userMapper.selectById(tokenRow.getUserId());
    if (user == null) {
      throw new IllegalArgumentException("用户不存在");
    }

    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    String oldName = user.getUsername() == null ? "" : user.getUsername().trim();
    String newName = StringUtils.hasText(username) ? username.trim() : "";
    boolean wantRename = StringUtils.hasText(newName) && !newName.equals(oldName);
    boolean wantPwd = StringUtils.hasText(oldPassword) || StringUtils.hasText(newPassword);
    if (!wantRename && !wantPwd) {
      throw new IllegalArgumentException("请修改姓名或密码后再保存");
    }

    boolean renamed = false;
    boolean pwdChanged = false;

    if (wantRename) {
      if (isReservedUsername(oldName)) {
        throw new IllegalArgumentException("配置中的管理员姓名不可在此修改，请联系运维调整配置");
      }
      if (newName.length() > 80) {
        throw new IllegalArgumentException("姓名过长（最多 80 字）");
      }
      if (isReservedUsername(newName)) {
        throw new IllegalArgumentException("该姓名为系统保留，不可使用");
      }
      FileVaultUser clash = userMapper.selectByUsername(newName);
      if (clash != null && !Objects.equals(clash.getId(), user.getId())) {
        throw new IllegalArgumentException("该姓名已被其他用户使用");
      }
      user.setUsername(newName);
      renamed = true;
    }

    if (wantPwd) {
      if (!StringUtils.hasText(oldPassword) || !StringUtils.hasText(newPassword)) {
        throw new IllegalArgumentException("请填写原密码和新密码");
      }
      if (Objects.equals(oldPassword, newPassword)) {
        throw new IllegalArgumentException("新密码不能与原密码相同");
      }
      PasswordPolicy.validateOrThrow(newPassword);
      if (!PasswordHashes.matches(oldPassword, user.getPassword())) {
        writeLoginLog(user.getId(), user.getUsername(), ACTION_PASSWORD_CHANGE, false, token, ip, ua, uri, "原密码错误");
        throw new IllegalArgumentException("原密码错误");
      }
      user.setPassword(PasswordHashes.hash(newPassword));
      user.setMustChangePassword(false);
      pwdChanged = true;
    }

    user.setUpdatedAt(LocalDateTime.now());
    userMapper.updateById(user);

    if (renamed) {
      syncUsernameReferences(oldName, user.getUsername());
    }
    if (pwdChanged) {
      revokeTokensForUser(user.getId());
    } else if (renamed) {
      retargetActiveTokens(user.getId(), user.getUsername());
    }

    StringBuilder detail = new StringBuilder("个人中心更新");
    if (renamed) {
      detail.append("：姓名 ").append(oldName).append(" → ").append(user.getUsername());
      detail.append(pwdChanged ? "（已换发登录态）" : "（已对齐换发 token）");
    } else {
      detail.append("：").append(user.getUsername());
    }
    if (pwdChanged) {
      detail.append("（已改密码）");
    }
    writeLoginLog(user.getId(), user.getUsername(),
        pwdChanged ? ACTION_PASSWORD_CHANGE : ACTION_PROFILE_CHANGE,
        true, token, ip, ua, uri, detail.toString());

    Map<String, Object> out = new LinkedHashMap<>();
    out.put("username", user.getUsername());
    out.put("isManager", isManager(user.getUsername()));
    out.put("renamed", renamed);
    out.put("passwordChanged", pwdChanged);
    out.put("mustChangePassword", false);
    if (pwdChanged) {
      LocalDateTime now = LocalDateTime.now();
      String newToken = UUID.randomUUID().toString().replace("-", "");
      FileVaultToken row = new FileVaultToken();
      row.setToken(newToken);
      row.setUserId(user.getId());
      row.setUsername(user.getUsername());
      row.setStatus(TOKEN_STATUS_ACTIVE);
      row.setClientIp(ip);
      row.setUserAgent(ua);
      row.setLoginIp(ip);
      row.setLoginAt(now);
      row.setLastUsedAt(now);
      row.setUseCount(1);
      row.setCreatedAt(now);
      insertTokenRow(row);
      tokenRuntimeCache.putFromEntity(row);
      out.put("token", newToken);
      out.put("loginAt", now.toString());
      out.put("loginIp", ip);
    } else if (renamed) {
      try {
        Map<String, Object> aligned = alignSession(token, "permission", request);
        if (aligned != null && aligned.get("token") != null) {
          out.put("token", aligned.get("token"));
          out.put("replaced", aligned.get("replaced"));
        }
      } catch (Exception e) {
        log.warn("改姓名后对齐会话失败：{}", e.getMessage());
      }
    }
    return out;
  }

  @Override
  public List<Map<String, Object>> listUsers(String token) {
    requireManager(token);
    List<FileVaultUser> users = userMapper.selectList(
        new LambdaQueryWrapper<FileVaultUser>().orderByDesc(FileVaultUser::getCreatedAt));
    List<Map<String, Object>> out = new ArrayList<>();
    for (FileVaultUser u : users) {
      // 别人也查不到超级管理员这个用户
      if (isHiddenFromAclPicker(u.getUsername())) {
        continue;
      }
      out.add(toUserView(u));
    }
    return out;
  }

  @Override
  public List<String> listPublicUsernames() {
    // 登录页不再展示用户列表，接口恒返回空
    return Collections.emptyList();
  }

  @Override
  public boolean mustChangePassword(String username) {
    if (!StringUtils.hasText(username) || isBootstrapAdmin(username)) {
      return false;
    }
    FileVaultUser user = userMapper.selectByUsername(username.trim());
    return resolveMustChangePassword(user);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> adminCreateUser(String token, String username, String password, String remark,
                                             HttpServletRequest request) {
    FileVaultToken mgr = requireManager(token);
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
      throw new IllegalArgumentException("姓名和密码不能为空");
    }
    String realName = username.trim();
    if (isReservedUsername(realName)) {
      throw new IllegalArgumentException("不可创建超级管理员账号");
    }
    if (userMapper.selectByUsername(realName) != null) {
      throw new IllegalArgumentException("该姓名已存在");
    }

    LocalDateTime now = LocalDateTime.now();
    FileVaultUser user = new FileVaultUser();
    PasswordPolicy.validateOrThrow(password);
    user.setUsername(realName);
    user.setPassword(PasswordHashes.hash(password));
    user.setMustChangePassword(true);
    user.setEnabled(true);
    user.setRemark(StringUtils.hasText(remark) ? remark.trim() : null);
    user.setLoginCount(0);
    user.setCreatedAt(now);
    user.setUpdatedAt(now);
    userMapper.insert(user);

    writeLoginLog(mgr.getUserId(), mgr.getUsername(), ACTION_ADMIN_CREATE, true, token, ip, ua, uri,
        "创建用户：" + realName);
    return toUserView(user);
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void adminSetEnabled(String token, Long userId, boolean enabled, HttpServletRequest request) {
    FileVaultToken mgr = requireManager(token);
    FileVaultUser user = requireUserById(userId);
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    user.setEnabled(enabled);
    user.setUpdatedAt(LocalDateTime.now());
    userMapper.updateById(user);

    if (!enabled) {
      revokeTokensForUser(userId);
    }

    writeLoginLog(mgr.getUserId(), mgr.getUsername(),
        enabled ? ACTION_ADMIN_ENABLE : ACTION_ADMIN_DISABLE, true, token, ip, ua, uri,
        (enabled ? "启用" : "禁用") + "用户：" + user.getUsername());
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public void adminResetPassword(String token, Long userId, String newPassword, HttpServletRequest request) {
    FileVaultToken mgr = requireManager(token);
    if (!StringUtils.hasText(newPassword)) {
      throw new IllegalArgumentException("请填写新密码");
    }
    PasswordPolicy.validateOrThrow(newPassword);
    FileVaultUser user = requireUserById(userId);
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    user.setPassword(PasswordHashes.hash(newPassword));
    user.setMustChangePassword(true);
    user.setUpdatedAt(LocalDateTime.now());
    userMapper.updateById(user);
    revokeTokensForUser(userId);

    writeLoginLog(mgr.getUserId(), mgr.getUsername(), ACTION_ADMIN_RESET_PWD, true, token, ip, ua, uri,
        "重置密码：" + user.getUsername());
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public Map<String, Object> adminUpdateUser(String token, Long userId, String username, String password, String remark,
                                             HttpServletRequest request) {
    FileVaultToken mgr = requireManager(token);
    FileVaultUser user = requireUserById(userId);
    if (isReservedUsername(user.getUsername()) || isManager(user.getUsername())) {
      throw new IllegalArgumentException("不可修改超级管理员账号");
    }

    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    String oldName = user.getUsername();
    String oldRemark = user.getRemark() == null ? "" : user.getRemark().trim();
    boolean renamed = false;
    boolean pwdChanged = false;
    boolean remarkChanged = false;

    if (StringUtils.hasText(username)) {
      String newName = username.trim();
      if (!StringUtils.hasText(newName)) {
        throw new IllegalArgumentException("请填写姓名");
      }
      if (isReservedUsername(newName)) {
        throw new IllegalArgumentException("该姓名为系统保留，不可使用");
      }
      if (!newName.equals(oldName)) {
        FileVaultUser clash = userMapper.selectByUsername(newName);
        if (clash != null && !Objects.equals(clash.getId(), userId)) {
          throw new IllegalArgumentException("该姓名已被其他用户使用");
        }
        user.setUsername(newName);
        renamed = true;
      }
    }

    if (password != null && !password.isEmpty()) {
      PasswordPolicy.validateOrThrow(password);
      if (!PasswordHashes.matches(password, user.getPassword())) {
        user.setPassword(PasswordHashes.hash(password));
        user.setMustChangePassword(true);
        pwdChanged = true;
      }
    }

    if (remark != null) {
      String nextRemark = StringUtils.hasText(remark) ? remark.trim() : "";
      remarkChanged = !nextRemark.equals(oldRemark);
      user.setRemark(nextRemark.isEmpty() ? null : nextRemark);
    }

    user.setUpdatedAt(LocalDateTime.now());
    userMapper.updateById(user);

    if (renamed) {
      syncUsernameReferences(oldName, user.getUsername());
    }
    if (pwdChanged) {
      revokeTokensForUser(userId);
    } else if (renamed) {
      retargetActiveTokens(user.getId(), user.getUsername());
    } else if (remarkChanged) {
      markAuthAlignDirty(user.getUsername());
    }

    StringBuilder detail = new StringBuilder("更新用户");
    if (renamed) {
      detail.append("：姓名 ").append(oldName).append(" → ").append(user.getUsername());
      detail.append(pwdChanged ? "（已吊销旧登录态）" : "（已触发会话对齐）");
    } else {
      detail.append("：").append(user.getUsername());
    }
    if (pwdChanged) {
      detail.append("（已改密码）");
    }
    if (remarkChanged && !pwdChanged) {
      detail.append("（备注已更新，已触发会话对齐）");
    }
    writeLoginLog(mgr.getUserId(), mgr.getUsername(), ACTION_ADMIN_UPDATE, true, token, ip, ua, uri, detail.toString());
    return toUserView(user);
  }

  /** 姓名变更时同步业务表中的冗余 username（含产销 excel_files、门户角色） */
  private void syncUsernameReferences(String oldName, String newName) {
    if (!StringUtils.hasText(oldName) || !StringUtils.hasText(newName) || oldName.equals(newName)) {
      return;
    }
    LambdaUpdateWrapper<FileVaultCategory> cw = new LambdaUpdateWrapper<>();
    cw.eq(FileVaultCategory::getOwnerUsername, oldName).set(FileVaultCategory::getOwnerUsername, newName);
    categoryMapper.update(null, cw);

    LambdaUpdateWrapper<FileVaultItem> iw = new LambdaUpdateWrapper<>();
    iw.eq(FileVaultItem::getOwnerUsername, oldName).set(FileVaultItem::getOwnerUsername, newName);
    itemMapper.update(null, iw);

    LambdaUpdateWrapper<FileVaultCategoryAcl> aw = new LambdaUpdateWrapper<>();
    aw.eq(FileVaultCategoryAcl::getUsername, oldName).set(FileVaultCategoryAcl::getUsername, newName);
    categoryAclMapper.update(null, aw);

    // 外发泰国管理员：新名已有则删旧，避免重复
    List<OutThPageAdmin> newOutTh = outThPageAdminMapper.selectList(
        new LambdaQueryWrapper<OutThPageAdmin>().eq(OutThPageAdmin::getUsername, newName));
    if (newOutTh != null && !newOutTh.isEmpty()) {
      outThPageAdminMapper.delete(
          new LambdaQueryWrapper<OutThPageAdmin>().eq(OutThPageAdmin::getUsername, oldName));
    } else {
      LambdaUpdateWrapper<OutThPageAdmin> ow = new LambdaUpdateWrapper<>();
      ow.eq(OutThPageAdmin::getUsername, oldName).set(OutThPageAdmin::getUsername, newName);
      outThPageAdminMapper.update(null, ow);
    }

    // 产销等业务文件归属
    LambdaUpdateWrapper<ExcelFile> ew = new LambdaUpdateWrapper<>();
    ew.eq(ExcelFile::getUploaderUsername, oldName).set(ExcelFile::getUploaderUsername, newName);
    excelFileMapper.update(null, ew);

    // 门户角色：同 role_id 已挂新名则删旧，其余改名
    List<PortalUserRole> newRoles = portalUserRoleMapper.selectList(
        new LambdaQueryWrapper<PortalUserRole>().eq(PortalUserRole::getUsername, newName));
    Set<Long> newRoleIds = new HashSet<>();
    if (newRoles != null) {
      for (PortalUserRole r : newRoles) {
        if (r != null && r.getRoleId() != null) {
          newRoleIds.add(r.getRoleId());
        }
      }
    }
    List<PortalUserRole> oldRoles = portalUserRoleMapper.selectList(
        new LambdaQueryWrapper<PortalUserRole>().eq(PortalUserRole::getUsername, oldName));
    if (oldRoles != null) {
      for (PortalUserRole r : oldRoles) {
        if (r == null) {
          continue;
        }
        if (r.getRoleId() != null && newRoleIds.contains(r.getRoleId())) {
          portalUserRoleMapper.deleteById(r.getId());
        } else {
          r.setUsername(newName);
          portalUserRoleMapper.updateById(r);
        }
      }
    }

    log.info("已同步姓名冗余引用 {} → {}", oldName, newName);
  }

  private FileVaultToken requireManager(String token) {
    FileVaultToken row = requireToken(token);
    String name = row.getUsername();
    if (isManager(name)) {
      return row;
    }
    if (portalAccessService != null
        && (portalAccessService.userHasPageKey(name, "userManage")
            || portalAccessService.userHasPageKey(name, "userManageOutth"))) {
      return row;
    }
    throw new IllegalArgumentException("无权访问用户管理，请先在权限矩阵授权「账号管理」或「外发泰国权限」");
  }

  private FileVaultUser requireUserById(Long userId) {
    if (userId == null) {
      throw new IllegalArgumentException("用户不存在");
    }
    FileVaultUser user = userMapper.selectById(userId);
    if (user == null) {
      throw new IllegalArgumentException("用户不存在");
    }
    return user;
  }

  private Map<String, Object> toUserView(FileVaultUser u) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", u.getId());
    m.put("username", u.getUsername());
    m.put("enabled", u.getEnabled() == null || u.getEnabled());
    m.put("remark", u.getRemark());
    m.put("loginCount", u.getLoginCount());
    m.put("lastLoginAt", u.getLastLoginAt() != null ? u.getLastLoginAt().toString() : null);
    m.put("createdAt", u.getCreatedAt() != null ? u.getCreatedAt().toString() : null);
    m.put("isManager", isManager(u.getUsername()));
    m.put("mustChangePassword", resolveMustChangePassword(u));
    return m;
  }

  private void revokeTokensForUser(Long userId) {
    if (userId == null) {
      return;
    }
    LambdaQueryWrapper<FileVaultToken> qw = new LambdaQueryWrapper<>();
    qw.eq(FileVaultToken::getUserId, userId).eq(FileVaultToken::getStatus, TOKEN_STATUS_ACTIVE);
    List<FileVaultToken> tokens = tokenMapper.selectList(qw);
    for (FileVaultToken t : tokens) {
      t.setStatus("revoked");
      tokenMapper.updateById(t);
      tokenRuntimeCache.remove(t.getToken());
    }
  }

  private void revokeTokensForUsername(String username) {
    if (!StringUtils.hasText(username)) {
      return;
    }
    LambdaQueryWrapper<FileVaultToken> qw = new LambdaQueryWrapper<>();
    qw.eq(FileVaultToken::getUsername, username.trim())
        .eq(FileVaultToken::getStatus, TOKEN_STATUS_ACTIVE);
    List<FileVaultToken> tokens = tokenMapper.selectList(qw);
    for (FileVaultToken t : tokens) {
      t.setStatus("revoked");
      tokenMapper.updateById(t);
      tokenRuntimeCache.remove(t.getToken());
    }
  }

  private void insertTokenRow(FileVaultToken row) {
    Long id = tokenMapper.insertToken(row);
    if (id == null) {
      throw new IllegalStateException("登录令牌已写入，但没有取回编号");
    }
    row.setId(id);
  }

  private static String rootMessage(Throwable e) {
    String detail = e.getMessage();
    Throwable root = e;
    while (root.getCause() != null) {
      root = root.getCause();
    }
    if (root.getMessage() != null && !root.getMessage().isBlank()) {
      detail = root.getMessage();
    }
    return detail == null ? "" : detail;
  }

  private FileVaultToken requireToken(String token) {
    if (!StringUtils.hasText(token)) {
      throw new IllegalArgumentException("未登录");
    }
    FileVaultTokenRuntimeCache.CachedToken cached = tokenRuntimeCache.get(token.trim());
    if (cached != null) {
      if (isCachedTokenExpired(cached)) {
        revokeCachedToken(token.trim(), cached);
        throw new IllegalArgumentException("登录已过期，请重新登录");
      }
      FileVaultToken row = new FileVaultToken();
      row.setToken(cached.getToken());
      row.setUserId(cached.getUserId());
      row.setUsername(cached.getUsername());
      row.setLoginAt(cached.getLoginAt());
      row.setLastUsedAt(cached.getLastUsedAt());
      row.setUseCount(cached.getUseCount());
      return row;
    }
    FileVaultToken row = tokenMapper.selectByToken(token.trim());
    if (row == null || isReplacedWithinGrace(row)) {
      if (row != null && isReplacedWithinGrace(row)) {
        FileVaultToken active = latestActiveToken(row);
        if (active != null) {
          return active;
        }
      }
      throw new IllegalArgumentException("登录已失效，请重新登录");
    }
    if (!TOKEN_STATUS_ACTIVE.equalsIgnoreCase(String.valueOf(row.getStatus()))) {
      throw new IllegalArgumentException("登录已失效，请重新登录");
    }
    if (isTokenExpired(row)) {
      revokeTokenEntity(row);
      throw new IllegalArgumentException("登录已过期，请重新登录");
    }
    tokenRuntimeCache.putFromEntity(row);
    return row;
  }

  private void writeLoginLog(Long userId,
                             String username,
                             String action,
                             boolean success,
                             String token,
                             String ip,
                             String ua,
                             String uri,
                             String message) {
    try {
      FileVaultLoginLog logRow = new FileVaultLoginLog();
      logRow.setUserId(userId);
      logRow.setUsername(username);
      logRow.setAction(action);
      logRow.setSuccess(success);
      logRow.setToken(maskTokenForLog(token));
      logRow.setClientIp(ip);
      logRow.setUserAgent(ua);
      logRow.setRequestUri(uri);
      logRow.setMessage(message);
      logRow.setCreatedAt(LocalDateTime.now());
      loginLogMapper.insert(logRow);
    } catch (Exception e) {
      log.warn("写入文件库登录日志失败：{}", e.getMessage());
    }
    if (!success && ACTION_LOGIN_FAIL.equals(action) && loginAlertService != null) {
      loginAlertService.notifyLoginError(username, message);
    }
  }

  /** 日志仅存 token 后 4 位，避免完整凭证落库 */
  private static String maskTokenForLog(String token) {
    if (!StringUtils.hasText(token)) {
      return null;
    }
    String trimmed = token.trim();
    if (trimmed.length() <= 4) {
      return "****";
    }
    return "..." + trimmed.substring(trimmed.length() - 4);
  }
}
