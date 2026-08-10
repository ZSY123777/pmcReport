# Budget Nginx 部署指南

## 📋 您当前的 Nginx 配置分析

### 访问路径映射

| 浏览器请求 | Nginx处理 | 实际文件 |
|-----------|----------|---------|
| `http://server/budget/` | → alias → | `/home/l/local/budget/dist/index.html` ✅ |
| `http://server/budget/viewer.html` | → alias → | `/home/l/local/budget/dist/viewer.html` ✅ |
| `http://server/poi-api/budget/import` | → proxy → | `http://localhost:8081/poi-api/budget/import` ✅ |

## ⚠️ 需要修改的地方

您的nginx配置中有个小问题需要修复：

### 当前配置（有问题）
```nginx
location /budget/ {
    alias /home/l/local/budget/dist/;
    index index.html;
    try_files $uri $uri/ /index.html;  # ❌ 这里有问题
}
```

**问题**：使用 `alias` 时，`try_files` 中的 `/index.html` 是相对于服务器根目录的，不是相对于 alias 目录。

### 修改后的配置（推荐）
```nginx
location /budget/ {
    alias /home/l/local/budget/dist/;
    index index.html;
    try_files $uri $uri/ /budget/index.html;  # ✅ 修改这里
}
```

或者更简单的方式（推荐）：
```nginx
location /budget/ {
    alias /home/l/local/budget/dist/;
    index index.html;
    try_files $uri $uri/ =404;  # ✅ 找不到文件就返回404
}
```

## ✅ 完整的推荐配置

```nginx
server {
    listen 80 default_server;
    listen [::]:80 default_server;
    server_name _;

    # 禁止根路径访问
    location / {
        return 403;
    }

    # 前端静态资源 - Budget
    location /budget/ {
        alias /home/l/local/budget/dist/;
        index index.html;
        
        # 直接返回文件，找不到就404（适合纯静态文件）
        try_files $uri $uri/ =404;
        
        # 设置静态资源缓存
        location ~* \.(js|css|png|jpg|jpeg|gif|ico|svg|woff|woff2|ttf|eot)$ {
            expires 30d;
            add_header Cache-Control "public, immutable";
        }
        
        # HTML文件不缓存
        location ~* \.html$ {
            expires -1;
            add_header Cache-Control "no-cache, no-store, must-revalidate";
        }
    }

    # 后端API代理 - POI Service
    location /poi-api/ {
        proxy_pass http://localhost:8081/poi-api/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        
        # 文件上传大小限制
        client_max_body_size 50m;
        
        # 超时设置
        proxy_connect_timeout 60s;
        proxy_send_timeout 60s;
        proxy_read_timeout 60s;
    }

    # 其他后端API - Prod API
    location /prod-api/ {
        proxy_pass http://localhost:8080/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
    }
}
```

## 🚀 部署步骤

### 1. 构建前端
```bash
cd d:\pmc_master\pmc_code\budget
npm run build
```

### 2. 上传到服务器
```bash
# 上传 dist 目录中的所有文件
scp -r dist/* user@server:/home/l/local/budget/dist/

# 确保包含以下文件：
# - index.html
# - viewer.html  ← 重要！
# - static/
```

### 3. 验证文件
```bash
# 登录服务器
ssh user@server

# 检查文件是否存在
ls -la /home/l/local/budget/dist/
# 应该看到：
# - index.html
# - viewer.html
# - static/
#   - css/
#   - js/
```

### 4. 修改 Nginx 配置
```bash
sudo nano /etc/nginx/sites-available/default
# 或
sudo nano /etc/nginx/nginx.conf

# 修改 try_files 那行
```

### 5. 测试并重载 Nginx
```bash
# 测试配置
sudo nginx -t

# 重新加载配置
sudo nginx -s reload
```

### 6. 启动后端服务
```bash
cd /path/to/poi-service
java -jar poi-service-1.0.0.jar
# 或使用启动脚本
```

## 🧪 验证部署

### 1. 测试主页
```bash
curl -I http://your-server/budget/
# 应该返回 200 OK
```

### 2. 测试 viewer.html
```bash
curl -I http://your-server/budget/viewer.html
# 应该返回 200 OK
```

### 3. 测试 API
```bash
curl http://your-server/poi-api/test/health
# 应该返回后端健康检查结果
```

### 4. 浏览器测试
1. 打开：`http://your-server/budget/`
2. 导入一个Excel文件
3. 点击"查看原文件"
4. 应该在新标签页打开：`http://your-server/budget/viewer.html?fileId=xxx`

## 📁 部署后的目录结构

```
/home/l/local/budget/dist/
├── index.html              # 主应用入口
├── viewer.html             # Excel查看器（重要！）
├── static/                 # 静态资源
│   ├── css/
│   │   ├── app.xxx.css
│   │   └── chunk-*.css
│   └── js/
│       ├── app.xxx.js
│       ├── chunk-libs.xxx.js
│       └── chunk-*.js
└── template/              # 模板文件（如果有）
```

## ✅ 关键点

1. **viewer.html 必须存在** - 构建时会自动复制到 dist 目录
2. **try_files 配置** - 使用 `=404` 或完整路径 `/budget/index.html`
3. **文件权限** - 确保 nginx 有读取权限
   ```bash
   chmod 755 /home/l/local/budget/dist
   chmod 644 /home/l/local/budget/dist/*.html
   ```

## 🐛 常见问题排查

### 问题1: viewer.html 404
```bash
# 检查文件是否存在
ls -la /home/l/local/budget/dist/viewer.html

# 如果不存在，重新构建
cd budget
npm run build
# 确认 dist 目录中有 viewer.html
```

### 问题2: viewer.html 打开但白屏
- 检查浏览器控制台
- 可能是CDN加载失败（检查网络连接）
- 可能是API请求失败（检查 /poi-api 代理）

### 问题3: API 404
```bash
# 检查后端是否运行
curl http://localhost:8081/poi-api/test/health

# 检查nginx代理
curl http://localhost/poi-api/test/health
```

## 📊 访问路径总结

| 页面 | 开发环境 | 生产环境 |
|------|---------|---------|
| 主页 | `http://localhost:8091/` | `http://server/budget/` |
| Viewer | `http://localhost:8091/viewer.html?fileId=1` | `http://server/budget/viewer.html?fileId=1` |

---

**只要修改 nginx 的 try_files 配置，您当前的配置就完全可以工作！** ✅

