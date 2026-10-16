package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.auth.FileVaultLoginRateLimiter;
import com.poi.auth.FileVaultTokenRuntimeCache;
import com.poi.config.FileVaultAuthProperties;
import com.poi.entity.ExcelFile;
import com.poi.entity.FileVaultCategory;
import com.poi.entity.FileVaultCategoryAcl;
import com.poi.entity.FileVaultItem;
import com.poi.entity.FileVaultLoginLog;
import com.poi.entity.FileVaultToken;
import com.poi.entity.FileVaultUser;
import com.poi.entity.OutThPageAdmin;
import com.poi.entity.PortalUserRole;
import com.poi.mapper.ExcelFileMapper;
import com.poi.mapper.FileVaultCategoryAclMapper;
import com.poi.mapper.FileVaultCategoryMapper;
import com.poi.mapper.FileVaultItemMapper;
import com.poi.mapper.FileVaultLoginLogMapper;
import com.poi.mapper.FileVaultTokenMapper;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.mapper.OutThPageAdminMapper;
import com.poi.mapper.PortalUserRoleMapper;
import com.poi.service.FileVaultAuthService;
import com.poi.util.HttpRequestUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import javax.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

  @Autowired
  private FileVaultUserMapper userMapper;

  @Autowired
  private FileVaultTokenMapper tokenMapper;

  @Autowired
  private FileVaultLoginLogMapper loginLogMapper;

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

  @PostConstruct
  @Override
  public void bootstrapAdminIfNeeded() {
    try {
      ensureSuperAdmin();
      warmUpTokenCache();
    } catch (Exception e) {
      log.warn("文件库账号初始化跳过（可能未执行 file_vault_prod_release.sql）：{}", e.getMessage());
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
        tokenMapper.insert(row);
      } catch (Exception e) {
        throw new IllegalArgumentException(
            "配置超管登录失败：请先执行 sql/file_vault_config_admin.sql（允许 token.user_id 为空）");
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
    if (!Objects.equals(password, user.getPassword())) {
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
    tokenMapper.insert(row);

    user.setLoginCount((user.getLoginCount() == null ? 0 : user.getLoginCount()) + 1);
    user.setLastLoginAt(now);
    user.setUpdatedAt(now);
    userMapper.updateById(user);

    tokenRuntimeCache.putFromEntity(row);
    writeLoginLog(user.getId(), user.getUsername(), ACTION_LOGIN_SUCCESS, true, token, ip, ua, uri, "登录成功");

    return buildAuthResponse(user.getUsername(), token, now, ip);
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
    if (password.length() < 4) {
      throw new IllegalArgumentException("密码至少 4 位，请设置更长一些的密码");
    }
    if (userMapper.selectByUsername(realName) != null) {
      writeLoginLog(null, realName, ACTION_REGISTER, false, null, ip, ua, uri, "姓名已存在");
      throw new IllegalArgumentException("该姓名已被注册，请直接登录或更换姓名");
    }

    LocalDateTime now = LocalDateTime.now();
    FileVaultUser user = new FileVaultUser();
    user.setUsername(realName);
    user.setPassword(password);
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
    tokenMapper.insert(row);

    user.setLoginCount(1);
    user.setLastLoginAt(now);
    userMapper.updateById(user);

    tokenRuntimeCache.putFromEntity(row);
    writeLoginLog(user.getId(), user.getUsername(), ACTION_REGISTER, true, token, ip, ua, uri, "注册成功");

    return buildAuthResponse(user.getUsername(), token, now, ip);
  }

  private Map<String, Object> buildAuthResponse(String username, String token, LocalDateTime loginAt, String ip) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("token", token);
    out.put("username", username);
    out.put("loginAt", loginAt.toString());
    out.put("loginIp", ip);
    out.put("isManager", isManager(username));
    return out;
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
      }
    }

    if (!out.containsKey("username")) {
      out.put("username", row.getUsername());
      out.put("isManager", isManager(row.getUsername()));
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
    return out;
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
      writeLoginLog(row.getUserId(), row.getUsername(), ACTION_LOGOUT, true, trimmed, ip, ua, uri, "主动退出");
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

    FileVaultToken row = tokenMapper.selectActiveByToken(trimmed);
    if (row == null) {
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

  private boolean isTokenExpired(FileVaultToken row) {
    if (row == null) {
      return true;
    }
    LocalDateTime base = row.getLoginAt() != null ? row.getLoginAt() : row.getCreatedAt();
    if (base == null) {
      return false;
    }
    return base.plusDays(tokenTtlDays()).isBefore(LocalDateTime.now());
  }

  private boolean isCachedTokenExpired(FileVaultTokenRuntimeCache.CachedToken cached) {
    if (cached == null) {
      return true;
    }
    LocalDateTime base = cached.getLoginAt();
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
    // 姓名未变（含仅空白差异）时不做重名检索，避免只改密码误报「姓名已被使用」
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
      if (newPassword.length() < 4) {
        throw new IllegalArgumentException("新密码至少 4 位");
      }
      if (!Objects.equals(oldPassword, user.getPassword())) {
        writeLoginLog(user.getId(), user.getUsername(), ACTION_PASSWORD_CHANGE, false, token, ip, ua, uri, "原密码错误");
        throw new IllegalArgumentException("原密码错误");
      }
      user.setPassword(newPassword);
      pwdChanged = true;
    }

    user.setUpdatedAt(LocalDateTime.now());
    userMapper.updateById(user);

    if (renamed) {
      syncUsernameReferences(oldName, user.getUsername());
    }
    // 改名或改密后一律吊销会话，避免 token.username 与 user 表分裂
    if (renamed || pwdChanged) {
      revokeTokensForUser(user.getId());
    }

    StringBuilder detail = new StringBuilder("个人中心更新");
    if (renamed) {
      detail.append("：姓名 ").append(oldName).append(" → ").append(user.getUsername());
      detail.append("（已吊销旧登录态）");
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
    // 登录/注册弹窗选人：所有启用账号均可点选（不因超管身份隐藏）
    List<FileVaultUser> users = userMapper.selectList(
        new LambdaQueryWrapper<FileVaultUser>()
            .eq(FileVaultUser::getEnabled, true)
            .orderByAsc(FileVaultUser::getUsername));
    List<String> out = new ArrayList<>();
    for (FileVaultUser u : users) {
      if (u == null || !StringUtils.hasText(u.getUsername())) {
        continue;
      }
      out.add(u.getUsername().trim());
    }
    return out;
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
    user.setUsername(realName);
    user.setPassword(password);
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
    if (newPassword.length() < 4) {
      throw new IllegalArgumentException("密码至少 4 位");
    }
    FileVaultUser user = requireUserById(userId);
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    user.setPassword(newPassword);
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
    boolean renamed = false;
    boolean pwdChanged = false;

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
      if (password.length() < 4) {
        throw new IllegalArgumentException("密码至少 4 位");
      }
      if (!Objects.equals(password, user.getPassword())) {
        user.setPassword(password);
        pwdChanged = true;
      }
    }

    if (remark != null) {
      user.setRemark(StringUtils.hasText(remark) ? remark.trim() : null);
    }

    user.setUpdatedAt(LocalDateTime.now());
    userMapper.updateById(user);

    if (renamed) {
      syncUsernameReferences(oldName, user.getUsername());
    }
    // 改名或改密后一律吊销会话，避免 token.username 与 user 表分裂
    if (renamed || pwdChanged) {
      revokeTokensForUser(userId);
    }

    StringBuilder detail = new StringBuilder("更新用户");
    if (renamed) {
      detail.append("：姓名 ").append(oldName).append(" → ").append(user.getUsername());
      detail.append("（已吊销旧登录态）");
    } else {
      detail.append("：").append(user.getUsername());
    }
    if (pwdChanged) {
      detail.append("（已改密码）");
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
    if (!isManager(row.getUsername())) {
      throw new IllegalArgumentException("无权访问权限管理，仅指定人员可进入");
    }
    return row;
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
    FileVaultToken row = tokenMapper.selectActiveByToken(token.trim());
    if (row == null) {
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
