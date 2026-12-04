# 放学线 Android 项目

完整原型打包成离线 WebView 应用，数据保存在手机本地。

## 用 Android Studio 生成 APK
1. 安装 Android Studio（Hedgehog 及以上），File → Open，选这个文件夹。
2. 等 Gradle 同步完成（首次会自动下载 SDK 34）。
3. 菜单 Build → Build Bundle(s) / APK(s) → Build APK(s)。
4. 点右下角 locate，得到 app/build/outputs/apk/debug/app-debug.apk，传到手机安装即可。

## 命令行
./gradlew assembleDebug   （需要已装 Android SDK，并设置 ANDROID_HOME）

## 网页内容在哪
app/src/main/assets/www/index.html（完整原型）。字体来自 Google Fonts，联网时用，离线自动回退系统字体。

## 签名与覆盖安装（重要）
- 签名库固定在 `signing/fangxuexian.jks`，配置写在 `app/build.gradle`，**永不删除、永不重新生成**。
- 密码通过环境变量 `FXX_STORE_PASS` / `FXX_KEY_PASS` 提供，构建前先 export。
- **debug 与 release 用同一证书**，两者可互相覆盖安装，不会丢数据。
- 升级只需安装新 APK，**不要卸载旧版**；卸载会清空 localStorage 里的课程和记录。
- 若换电脑构建，必须把这同一个 jks 拷过去，否则签名变化导致无法覆盖。
- 升级/换机前可在 App「设置 → 数据备份」导出 JSON，装好新版再导入。

## 构建命令
先设置环境变量：
```bash
export FXX_STORE_PASS='<签名库密码>'
export FXX_KEY_PASS='<签名库密码>'
export JAVA_HOME='D:/_backup_hermes_20261105/tools/jdk21'
export ANDROID_HOME='F:/Programs/Android/Local AndroidSdk'
export GRADLE_USER_HOME='D:/Hermes/.hermes/cache/scratch/gradle-home'
gradle clean assembleDebug assembleRelease --no-daemon
```
产物在 `app/build/outputs/apk/{debug,release}/`。
