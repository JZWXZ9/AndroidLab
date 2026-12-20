param(
    [string]$ServerHost = "120.24.49.132",
    [string]$ServerUser = "root",
    [string]$RemoteDir = "/opt/aircraft-server",
    [int]$SocketPort = 8888,
    [int]$HttpPort = 8080,
    [string]$KeyPath = (Join-Path $env:USERPROFILE ".ssh\Personal_Web_deploy")
)

$ErrorActionPreference = "Stop"
$jarPath = Join-Path $PSScriptRoot "dist\aircraft-server.jar"

if (-not (Test-Path $jarPath)) {
    throw "未找到 $jarPath，请先运行 .\build.ps1 打包。"
}
if (-not (Test-Path $KeyPath)) {
    throw "未找到 SSH 私钥：$KeyPath"
}

$target = "$ServerUser@$ServerHost"
Write-Host "1/4 检查远端 Java 环境与目录..." -ForegroundColor Cyan
ssh.exe -o IdentitiesOnly=yes -i "$KeyPath" $target "mkdir -p $RemoteDir/data && java -version"

Write-Host "2/4 上传 aircraft-server.jar 到 ${target}:${RemoteDir}/ ..." -ForegroundColor Cyan
scp.exe -o IdentitiesOnly=yes -i "$KeyPath" "$jarPath" "${target}:${RemoteDir}/aircraft-server.jar"

Write-Host "3/4 通过 systemd 重启远端飞机大战服务端 (Socket:$SocketPort, HTTP:$HttpPort)..." -ForegroundColor Cyan
$remoteCmd = @"
systemctl restart aircraft-server
sleep 2
systemctl is-active aircraft-server
journalctl -u aircraft-server -n 10 --no-pager
"@
ssh.exe -o IdentitiesOnly=yes -i "$KeyPath" $target $remoteCmd

Write-Host "4/4 公网 HTTP 健康检查..." -ForegroundColor Cyan
try {
    $resp = curl.exe -fsS --max-time 8 "http://${ServerHost}:${HttpPort}/api/health"
    Write-Host "公网探活成功：$resp" -ForegroundColor Green
} catch {
    Write-Warning "公网探活未响应，请确认阿里云安全组与服务器防火墙（ufw/firewalld）已放行 TCP $SocketPort 和 $HttpPort。"
}
