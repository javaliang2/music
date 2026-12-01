# 星海调频 自部署指南

本项目无需数据库，也不依赖第三方付费密钥，可部署到任意支持 Docker 或 Node.js 22+ 的服务器、NAS（群晖 / 飞牛 / 极空间）、Cloud Run、Railway 或 Fly.io。

## 方式一：Docker Compose 一键部署（推荐）

在项目根目录执行：

```bash
docker compose up -d --build
```

默认监听宿主机的 `3000` 端口，可通过环境变量更改端口：

```bash
PORT=8080 docker compose up -d --build
```

查看运行日志与健康检查状态：

```bash
docker compose ps
docker compose logs -f
```

## 方式二：Node.js 直接部署（不用 Docker）

需要 **Node.js 22+** 环境：

```bash
# 1. 安装依赖并构建前端静态文件
npm install
npm run build

# 2. 打包服务端入口（或直接使用 npx tsx server.ts 启动）
npx esbuild server.ts --bundle --platform=node --format=esm --packages=external --outfile=server.mjs

# 3. 生产环境启动
NODE_ENV=production PORT=3000 node server.mjs
```

也可配合 `pm2` 守护进程常驻运行：

```bash
NODE_ENV=production PORT=3000 pm2 start server.mjs --name xinghai-fm
```

## HTTPS 与反向代理注意事项

1. **PWA 桌面安装要求**：手机浏览器仅在 **HTTPS** 域名下允许将网页“安装到主屏幕 / 桌面”，建议前端使用 Nginx、Caddy 或 Cloudflare Tunnel 提供 HTTPS。
2. **关闭音频流缓冲**：使用 Nginx 时请参考 `deploy/nginx.conf.example`，为 `/api/stream` 和 `/api/webdav/stream` 设置 `proxy_buffering off;` 并调大 `proxy_read_timeout`，确保电台和个人曲库长连接收听不断流。
3. **WebDAV 安全限制**：服务端内置防内网穿透校验，个人曲库仅支持连接公网域名或公网 IP 的 WebDAV 服务（若 NAS 搭建于家庭宽带，请绑定公网域名与 HTTPS 证书后再连接）。
