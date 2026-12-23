# 本机 PostgreSQL 与 Redis 启动说明

本文档保留本机依赖的手动操作参考，不是服务当前运行状态证明。启动前核对实例归属；停止命令只适用于明确属于本项目且允许停止的实例。测试默认Redis端口6380，主环境默认6379；以实际授权配置及[开发指南](DEVELOPMENT.md)为准。

## 当前本机环境

- PostgreSQL 地址：`127.0.0.1:5432`
- PostgreSQL 数据目录：`D:\PostgreSQL\data`
- PostgreSQL 控制程序：`D:\PostgreSQL\bin\pg_ctl.exe`
- Redis 地址：`127.0.0.1:6379`
- Redis 程序目录：`D:\JavawebTools\Redis-8.0.1-Windows-x64-msys2-with-Service`
- Redis 配置文件：`D:\JavawebTools\Redis-8.0.1-Windows-x64-msys2-with-Service\redis.conf`

## 启动 PostgreSQL

在 PowerShell 中执行：

```powershell
& "D:\PostgreSQL\bin\pg_ctl.exe" start -D "D:\PostgreSQL\data" -l "D:\biyesheji\xuexitong\.codex-logs\postgres.log" -w
```

验证 PostgreSQL 是否启动成功：

```powershell
& "D:\PostgreSQL\bin\pg_isready.exe" -h 127.0.0.1 -p 5432 -U postgres
```

看到下面结果即表示可用：

```text
127.0.0.1:5432 - accepting connections
```

停止 PostgreSQL：

```powershell
& "D:\PostgreSQL\bin\pg_ctl.exe" stop -D "D:\PostgreSQL\data" -m fast
```

## 启动 Redis

在 PowerShell 中执行：

```powershell
Start-Process `
  -FilePath "D:\JavawebTools\Redis-8.0.1-Windows-x64-msys2-with-Service\redis-server.exe" `
  -ArgumentList "redis.conf" `
  -WorkingDirectory "D:\JavawebTools\Redis-8.0.1-Windows-x64-msys2-with-Service" `
  -WindowStyle Hidden
```

验证 Redis 是否启动成功：

```powershell
& "D:\JavawebTools\Redis-8.0.1-Windows-x64-msys2-with-Service\redis-cli.exe" -h 127.0.0.1 -p 6379 ping
```

看到下面结果即表示可用：

```text
PONG
```

停止 Redis：

```powershell
Get-CimInstance Win32_Process -Filter "Name = 'redis-server.exe'" |
  Where-Object { $_.ExecutablePath -like '*Redis-8.0.1-Windows-x64-msys2-with-Service*' } |
  ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
```

## 一键启动脚本

如果只是想快速启动两个依赖，可以直接复制执行：

```powershell
$logDir = "D:\biyesheji\xuexitong\.codex-logs"
New-Item -ItemType Directory -Path $logDir -Force | Out-Null

& "D:\PostgreSQL\bin\pg_ctl.exe" start `
  -D "D:\PostgreSQL\data" `
  -l "$logDir\postgres.log" `
  -w

Start-Process `
  -FilePath "D:\JavawebTools\Redis-8.0.1-Windows-x64-msys2-with-Service\redis-server.exe" `
  -ArgumentList "redis.conf" `
  -WorkingDirectory "D:\JavawebTools\Redis-8.0.1-Windows-x64-msys2-with-Service" `
  -WindowStyle Hidden

& "D:\PostgreSQL\bin\pg_isready.exe" -h 127.0.0.1 -p 5432 -U postgres
& "D:\JavawebTools\Redis-8.0.1-Windows-x64-msys2-with-Service\redis-cli.exe" -h 127.0.0.1 -p 6379 ping
```

## 一键停止脚本

```powershell
& "D:\PostgreSQL\bin\pg_ctl.exe" stop -D "D:\PostgreSQL\data" -m fast

Get-CimInstance Win32_Process -Filter "Name = 'redis-server.exe'" |
  Where-Object { $_.ExecutablePath -like '*Redis-8.0.1-Windows-x64-msys2-with-Service*' } |
  ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
```

## 注意事项

- 本机 Windows 服务 `postgresql-x64-15` 和 `Redis` 可能需要管理员权限启动；如果普通 PowerShell 无法 `Start-Service`，使用本文档中的普通进程方式即可。
- 当前项目的后端默认连接 `localhost:5432` 和 `localhost:6379`，所以先确认这两个端口可用，再启动后端。
- 如果 Redis 返回 `NOAUTH Authentication required`，先核对实例归属和项目配置，使用该实例已授权的凭据，或配置独立测试端口；不要停止不属于本项目的实例，也不要为启动项目移除既有认证。
- 仓库里有 `docker-compose.yml`，但如果本机没有 Docker CLI 或不想启动 backend/frontend 容器，就按本文档只启动 PG 和 Redis。
