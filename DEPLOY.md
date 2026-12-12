# 星海调频 — 项目介绍与 GitHub 部署指南

## 项目简介

**星海调频**是一个面向桌面端与移动端的全球华语音乐电台与实时资讯收听应用，支持 PWA 安装到手机桌面作为独立 App 使用。

核心特性：
- **全球华语电台与新闻时事**：收录中国大陆、香港、台湾、澳门、新马华语、北美澳新、全球网络及实时新闻时事广播，支持按地区与流派快速筛选。
- **WebDAV 个人曲库**：支持连接个人 WebDAV 网盘/NAS 播放无损及常见音频格式，连接会话在服务端按独立会话隔离，不留存账号密码。
- **移动端原生化体验**：提供手机端底部导航与全屏播放页、锁屏/通知栏切歌控制（Media Session）、熄屏保活与断线自动重连、日夜间模式切换。
- **零数据库轻量架构**：无需用户系统与外部数据库，电台收藏、最近收听、音量与主题偏好均保存在各自设备浏览器本地，适合直接分享给多人使用。

---

## 一、准备服务器环境

在服务器（Linux VPS / 群晖 / 飞牛 / 极空间等）上先检查 **Git** 与 **Docker（含 Docker Compose）** 是否已安装：

```bash
git --version
docker --version
docker compose version
```

### 安装 Git

根据服务器系统选择对应命令安装：

- **Ubuntu / Debian**：
  ```bash
  sudo apt update && sudo apt install -y git
  ```
- **CentOS / RHEL / Rocky Linux / AlmaLinux**：
  ```bash
  sudo dnf install -y git
  # 若是旧版 CentOS 7 使用：sudo yum install -y git
  ```
- **Alpine Linux**：
  ```bash
  apk add --no-cache git
  ```

### 安装 Docker（包含 Docker Compose）

```bash
curl -fsSL https://get.docker.com | sh
sudo systemctl enable --now docker
```

---

## 二、从 GitHub 克隆仓库到指定目录

只需在服务器上选择一个固定目录（例如 `/opt/xinghai-fm`），把您的 GitHub 仓库克隆进去即可：

```bash
# 1. 创建并进入父目录
sudo mkdir -p /opt
cd /opt

# 2. 克隆您的 GitHub 仓库（将下面地址替换为您的实际仓库地址）
sudo git clone https://github.com/您的用户名/您的仓库名.git xinghai-fm

# 3. 进入项目目录
cd /opt/xinghai-fm
```

> **如果是私有仓库（Private）**：
> - 方式 A：在 GitHub 生成 **Personal Access Token (PAT)**，`git clone` 时用户名填 GitHub 账号、密码填 Token。
> - 方式 B：在服务器生成 SSH 密钥并添加到 GitHub `Deploy Keys`，然后改用 `git clone git@github.com:您的用户名/您的仓库名.git xinghai-fm`。

---

## 三、启动服务

### 方式 A：Docker Compose 一键启动（推荐）

在 `/opt/xinghai-fm` 目录下执行：

```bash
docker compose up -d --build
```

- 默认仅绑定在宿主机本机回环地址 `127.0.0.1:8000`（不直接对公网开放端口，防止绕过防火墙暴露），供 Nginx / Caddy / Cloudflare Tunnel 反向代理使用，并默认通过 `TRUST_PROXY=1` 信任 1 层代理以按真实客户端 IP 独立限速。如需更换本地端口或临时直接对外开放端口（无反向代理直接公网访问时请务必设置 `TRUST_PROXY=false` 防止伪造请求头）：
  ```bash
  PORT=8080 docker compose up -d --build
  # 如无反向代理、确需直接开放端口监听（不推荐公网裸奔）：
  BIND_HOST=0.0.0.0 PORT=8000 TRUST_PROXY=false docker compose up -d --build
  ```
- 检查运行状态与日志：
  ```bash
  docker compose ps
  docker compose logs -f
  ```
- 验证接口是否正常：
  ```bash
  curl http://127.0.0.1:8000/api/health
  ```
  返回 `{"ok":true}` 即表示服务已就绪。

### 方式 B：不使用 Docker，直接用 Node.js 24+ 启动

```bash
cd /opt/xinghai-fm
npm install
npm run build
npx esbuild server.ts --bundle --platform=node --format=esm --packages=external --outfile=server.mjs
NODE_ENV=production PORT=8000 TRUST_PROXY=loopback node server.mjs
```

> - 若在 Nginx / Caddy 本机反向代理后直接运行 Node，建议保留 `TRUST_PROXY=loopback`（或 `TRUST_PROXY=1`），否则所有用户将共用 `127.0.0.1` 的限速与并发配额；若无代理直接公网监听，请去掉 `TRUST_PROXY` 或设为 `false`。
> - 建议使用 `pm2` 守护进程常驻运行：`NODE_ENV=production PORT=8000 TRUST_PROXY=loopback pm2 start server.mjs --name xinghai-fm`

---

## 四、绑定域名与开启 HTTPS（推荐）

手机浏览器需要 **HTTPS** 环境才能弹出“安装到桌面（PWA）”独立应用体验，且部分电台/WebDAV 在 HTTPS 下表现更稳定：

1. 将域名（如 `radio.example.com`）A 记录解析到您的服务器公网 IP。
2. 参考仓库内的 `deploy/nginx.conf.example` 配置 Nginx 反向代理（或使用 Caddy / Cloudflare Tunnel 自动签发 SSL 证书）。
3. **关键配置**：反向代理中必须对 `/api/stream` 和 `/api/webdav/stream` 关闭响应缓冲（`proxy_buffering off;`）并调大超时时间，避免收听过程中被代理主动断开。
4. **多级代理与 `TRUST_PROXY`**：`docker-compose.yml` 默认传入 `TRUST_PROXY=1`（适配「单层 Nginx / Caddy → 容器」）。若前置了 Cloudflare / CDN 再到 Nginx（共两层代理），请在 `.env` 中设置 `TRUST_PROXY=2`（或填写代理网段/IP 列表），以确保限速与并发配额按真实访客 IP 隔离。

---

## 四点五、双节点自动分流部署（可选：美国主站 + 国内/亚太中转节点）

如果您将主站部署在美国/海外，同时有第二台位于中国大陆、香港或新加坡的服务器，可两台服务器都使用本仓库部署，并在各自项目目录下新建 `.env` 文件（`cp .env.example .env`），再执行 `docker compose up -d --build`：

- **美国主站 `.env` 示例**（假设第二台节点域名为 `https://cn.example.com`）：
  ```env
  PORT=8000
  NODE_REGION=us
  CN_STREAM_PROXY_ORIGIN=https://cn.example.com
  ```
- **国内 / 香港 / 新加坡中转节点 `.env` 示例**（假设主站域名为 `https://us.example.com`）：
  ```env
  PORT=8000
  NODE_REGION=cn
  PRIMARY_SERVER_ORIGIN=https://us.example.com
  RELAY_ALLOWED_ORIGINS=https://us.example.com
  ```

> **提示**：两台节点都需要绑定有效的 **HTTPS** 域名；配置完成后，可在主站页面右上角「播放与音效设置 → 双节点音频分流」点击 **测试节点连通与延迟** 验证。

---

## 五、后续更新与小版本升级

### 1. 仅拉取 GitHub 最新代码并重建启动（Docker）

```bash
cd /opt/xinghai-fm
git pull
docker compose up -d --build
```

### 2. 同步拉取最新代码 + 更新容器内 Node.js 小版本（推荐定期执行）

使用 `--pull` 参数重新构建，可在拉取项目代码的同时自动获取 `node:24-alpine` 的最新安全补丁与小版本：

```bash
cd /opt/xinghai-fm
git pull
docker compose build --pull
docker compose up -d
```

（可选）清理更新后残留的旧镜像释放磁盘空间：

```bash
docker image prune -f
```

> 若需要跨大版本升级 Node.js（例如从 Node 24 升级到更高 LTS 版本），请先修改 `Dockerfile` 中的 `FROM node:24-alpine`，再执行上述 `docker compose build --pull && docker compose up -d`。

### 3. 纯 Node.js + pm2 部署方式的更新命令

```bash
cd /opt/xinghai-fm
git pull
npm install
npm run build
npx esbuild server.ts --bundle --platform=node --format=esm --packages=external --outfile=server.mjs
pm2 restart xinghai-fm
```
