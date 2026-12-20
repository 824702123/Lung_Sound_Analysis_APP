# Release signing

Android 安装包必须签名。`debug` APK 使用 Android 调试密钥自动签名，只用于本地测试；
公开分发的 APK 应使用维护者自己的 release keystore 签名。

## 1. 生成 release keystore（只需一次）

在仓库外的安全目录执行，并自己保管密码：

```powershell
keytool -genkeypair -v `
  -keystore C:\secure\lung-release.jks `
  -alias lung `
  -keyalg RSA `
  -keysize 4096 `
  -validity 10000
```

`keytool` 来自 JDK 17 的 `bin` 目录。

注意：

- 不要把 `.jks`、密码或环境变量文件提交到 GitHub；
- 丢失 release keystore 后，无法用同一身份给已安装用户升级；
- 需要把 keystore 和密码备份到安全位置。

## 2. 配置本地签名环境变量

在构建用的 PowerShell 会话中设置以下变量；不要把它们写进仓库：

```powershell
$env:LUNG_KEYSTORE_FILE = "C:/secure/lung-release.jks"
$env:LUNG_KEYSTORE_PASSWORD = "你的 keystore 密码"
$env:LUNG_KEY_ALIAS = "lung"
$env:LUNG_KEY_PASSWORD = "你的 key 密码"
```

`signingConfigs.release` 只在四个变量都设置时启用。

## 3. 构建并签名

```powershell
.\gradlew.bat :app:assembleRelease
```

四个环境变量都设置时，Gradle 会自动为 release 变体签名。产物通常在：

```text
app/build/outputs/apk/release/app-release.apk
```

验证：

```powershell
& "$env:ANDROID_HOME\build-tools\35.0.0\apksigner.bat" verify `
  --print-certs app\build\outputs\apk\release\app-release.apk
```

## 4. 上传 GitHub Releases

1. 为代码打 tag，例如 `v0.1.0`；
2. 在 GitHub Releases 中创建 release；
3. 只上传**签名后的** APK 作为 asset；
4. 附上 SHA-256、版本说明和兼容性说明；
5. 不要把 debug APK 当作正式 release 上传。

建议同时生成并发布校验值：

```powershell
Get-FileHash .\app\build\outputs\apk\release\app-release.apk -Algorithm SHA256
```

## 5. 后续版本

- 继续使用同一把 release keystore；
- 每次发布递增 `versionCode`，并更新 `versionName`；
- 用户从旧 release 升级时，签名必须一致；
- 不同签名的 APK 不能直接覆盖安装，通常需要先卸载旧版本。

## 当前兼容范围

- Android 10（API 29）及以上；
- `arm64-v8a`；
- 分析功能还需要设备支持 OpenGL ES 3.1/3.2 compute shader；
- 不连接 D2 听诊器也可以使用本地音频功能。
