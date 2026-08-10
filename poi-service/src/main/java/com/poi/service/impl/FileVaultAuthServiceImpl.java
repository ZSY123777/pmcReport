package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.poi.auth.FileVaultLoginRateLimiter;
import com.poi.auth.FileVaultTokenRuntimeCache;
import com.poi.config.FileVaultAuthProperties;
import com.poi.entity.FileVaultLoginLog;
import com.poi.entity.FileVaultToken;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FileVaultLoginLogMapper;
import com.poi.mapper.FileVaultTokenMapper;
import com.poi.mapper.FileVaultUserMapper;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
public class FileVaultAuthServiceImpl implements FileVaultAuthService {

  private static final String TOKEN_STATUS_ACTIVE = "active";
  private static final String ACTION_LOGIN_SUCCESS = "login_success";
  private static final String ACTION_LOGIN_FAIL = "login_fail";
  private static final String ACTION_LOGOUT = "logout";
  private static final String ACTION_PASSWORD_CHANGE = "password_change";
  private static final String ACTION_REGISTER = "register";
  private static final String ACTION_ADMIN_CREATE = "admin_create_user";
  private static final String ACTION_ADMIN_DISABLE = "admin_disable_user";
  private static final String ACTION_ADMIN_ENABLE = "admin_enable_user";
  private static final String ACTION_ADMIN_RESET_PWD = "admin_reset_password";

  @Autowired
  private FileVaultUserMapper userMapper;

  @Autowired
  private FileVaultTokenMapper tokenMapper;

  @Autowired
  private FileVaultLoginLogMapper loginLogMapper;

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

  /** 保证超级管理员 admin 存在且密码与配置一致（token 不设过期） */
  private void ensureSuperAdmin() {
    String username = authProperties.getBootstrapUsername();
    String password = authProperties.getBootstrapPassword();
    if (!StringUtils.hasText(username) || !StringUtils.hasText(password)) {
      return;
    }
    String name = username.trim();
    FileVaultUser existing = userMapper.selectByUsername(name);
    LocalDateTime now = LocalDateTime.now();
    if (existing == null) {
      Long count = userMapper.selectCount(new LambdaQueryWrapper<>());
      FileVaultUser user = new FileVaultUser();
      user.setUsername(name);
      user.setPassword(password);
      user.setEnabled(true);
      user.setRemark(count != null && count > 0 ? "超级管理员" : null);
      user.setLoginCount(0);
      user.setCreatedAt(now);
      user.setUpdatedAt(now);
      userMapper.insert(user);
      log.info("文件库已确保超级管理员账号：{}", name);
      return;
    }
    if (!Objects.equals(existing.getPassword(), password) || Boolean.FALSE.equals(existing.getEnabled())) {
      existing.setPassword(password);
      existing.setEnabled(true);
      existing.setUpdatedAt(now);
      userMapper.updateById(existing);
      log.info("文件库已同步超级管理员密码：{}", name);
    }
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

    return buildAuthResponse(user, token, now, ip);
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
    if (realName.length() < 2) {
      throw new IllegalArgumentException("姓名至少 2 个字");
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

    return buildAuthResponse(user, token, now, ip);
  }

  private Map<String, Object> buildAuthResponse(FileVaultUser user, String token, LocalDateTime loginAt, String ip) {
    Map<String, Object> out = new LinkedHashMap<>();
    out.put("token", token);
    out.put("username", user.getUsername());
    out.put("loginAt", loginAt.toString());
    out.put("loginIp", ip);
    out.put("isManager", isManager(user.getUsername()));
    return out;
  }

  @Override
  public boolean isManager(String username) {
    if (!StringUtils.hasText(username)) {
      return false;
    }
    String name = username.trim();
    if ("管理员".equals(name)) {
      return true;
    }
    if (authProperties.getBootstrapUsername() != null
        && name.equalsIgnoreCase(authProperties.getBootstrapUsername().trim())) {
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
    if (authProperties.getBootstrapUsername() != null
        && name.equalsIgnoreCase(authProperties.getBootstrapUsername().trim())) {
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
    out.put("username", row.getUsername());
    out.put("loginAt", row.getLoginAt() != null ? row.getLoginAt().toString() : null);
    out.put("lastUsedAt", row.getLastUsedAt() != null ? row.getLastUsedAt().toString() : null);
    out.put("useCount", row.getUseCount());
    out.put("isManager", isManager(row.getUsername()));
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
      revokeTokensForUser(row.getUserId());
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
  @Transactional(rollbackFor = Exception.class)
  public void changePassword(String token, String oldPassword, String newPassword, HttpServletRequest request) {
    if (!StringUtils.hasText(oldPassword) || !StringUtils.hasText(newPassword)) {
      throw new IllegalArgumentException("请填写原密码和新密码");
    }
    if (Objects.equals(oldPassword, newPassword)) {
      throw new IllegalArgumentException("新密码不能与原密码相同");
    }
    FileVaultToken tokenRow = requireToken(token);
    FileVaultUser user = userMapper.selectById(tokenRow.getUserId());
    String ip = HttpRequestUtils.clientIp(request);
    String ua = HttpRequestUtils.userAgent(request);
    String uri = request == null ? null : request.getRequestURI();

    if (user == null) {
      throw new IllegalArgumentException("用户不存在");
    }
    if (!Objects.equals(oldPassword, user.getPassword())) {
      writeLoginLog(user.getId(), user.getUsername(), ACTION_PASSWORD_CHANGE, false, token, ip, ua, uri, "原密码错误");
      throw new IllegalArgumentException("原密码错误");
    }

    LocalDateTime now = LocalDateTime.now();
    user.setPassword(newPassword);
    user.setUpdatedAt(now);
    userMapper.updateById(user);
    revokeTokensForUser(user.getId());
    writeLoginLog(user.getId(), user.getUsername(), ACTION_PASSWORD_CHANGE, true, token, ip, ua, uri, "修改密码成功");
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
    LambdaQueryWrapper<FileVaultToken> qw = new LambdaQueryWrapper<>();
    qw.eq(FileVaultToken::getUserId, userId).eq(FileVaultToken::getStatus, TOKEN_STATUS_ACTIVE);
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
