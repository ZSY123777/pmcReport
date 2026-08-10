# Budget 前端系统

预算数据的导入、查询和管理前端页面。

## 📦 开发环境

```bash
# 1. 安装依赖
npm install

# 2. 启动开发服务器（端口8091）
npm run dev

# 访问地址
http://localhost:8091/
http://localhost:8091/#/viewer?fileId=1
```

### 开发环境配置
- 端口：8091
- 路径：`/` (根路径)
- API代理：`/poi-api` → `http://localhost:8081/poi-api`

## 🚀 生产环境打包

```bash
# 方式1：使用脚本打包
bin\build.bat

# 方式2：手动打包
npm run build
```

打包完成后，将 `dist` 目录内的所有文件上传到服务器。

### 生产环境配置
- 部署路径：`/budget`
- 访问地址：`http://your-domain.com/budget/`
- Viewer页面：`http://your-domain.com/budget/#/viewer?fileId=1`
- API路径：`/poi-api/` (需要nginx代理)

## ⚙️ 环境配置文件

### `.env.development` - 开发环境
```env
VUE_APP_PUBLIC_PATH=/
VUE_APP_API_BASE_URL=/poi-api
VUE_APP_PORT=8091
```

### `.env.production` - 生产环境
```env
VUE_APP_PUBLIC_PATH=/budget
VUE_APP_API_BASE_URL=/poi-api
```

## 🔧 Nginx配置示例

```nginx
server {
    listen 80;
    server_name your-domain.com;

    # 前端静态资源
    location /budget {
        alias /var/www/budget;
        index index.html;
        try_files $uri $uri/ /budget/index.html;
    }

    # 后端API代理
    location /poi-api/ {
        proxy_pass http://localhost:8081/poi-api/;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        client_max_body_size 50m;
    }
}
```

## 📁 项目结构

```
budget/
├── .env.development      # 开发环境配置
├── .env.production       # 生产环境配置
├── src/
│   ├── config/          # 配置文件
│   ├── views/           # 页面
│   │   ├── Home.vue    # 主页
│   │   └── Viewer.vue  # Excel查看器
│   ├── router/          # 路由配置
│   ├── api/             # API接口
│   └── components/      # 组件
└── vue.config.js        # Vue配置
```

## 🌐 访问路径

| 环境 | 主页 | Viewer页面 |
|------|------|-----------|
| 开发 | `http://localhost:8091/` | `http://localhost:8091/#/viewer?fileId=1` |
| 生产 | `http://your-domain.com/budget/` | `http://your-domain.com/budget/#/viewer?fileId=1` |

## 🛠️ 技术栈

- Vue 3 + Vue Router
- Element Plus
- Axios
- LuckyExcel
