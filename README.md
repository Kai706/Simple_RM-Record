# 绵羊账目本 · Android 安装版

这是 绵羊账目本的安装版（APK）项目。界面和网页版一样，另外多了这些功能：

- **自动读取 TNG、银行、短信的交易通知**，进「待确认」列表，点一下入账（也可以设成全自动）
- 拍照 / 截图识别：在手机里离线完成（Google ML Kit），图片不会上传
- 手机自带的语音识别；在 TNG 里截图后「分享」给 绵羊账目本，可以直接识别
- 数据只存在手机里

> 说明：这份项目是在没法编译的环境里写的，Java 部分做过类型检查，界面和识别逻辑都测试过，但第一次编译如果出现红色报错，把报错截图发给 Claude 就能修好。

---

## 一、在 Mac 上生成 APK（大约 20–30 分钟，大部分时间在等下载）

1. **下载 Android Studio**（免费）：打开 https://developer.android.com/studio ，点下载。网站会自动选对 Mac 版本（Apple 芯片或 Intel）。打开下载的 `.dmg`，把 Android Studio 拖进「应用程序」。
2. **第一次打开 Android Studio**：选 *Do not import settings* → 一路点 *Next*，选 *Standard* → 许可协议点 *Accept* → *Finish*。它会下载 Android SDK，大约 1–3 GB，等它跑完。
3. **打开项目**：把 `RMBook-Android.zip` 解压。在 Android Studio 首页点 *Open*，选解压出来的 `RMBook-Android` 文件夹，弹出提示时点 *Trust Project*。
4. **等同步完成**：窗口底部会有进度条（Gradle sync），第一次要下载几分钟。
   - 如果提示 *Upgrade Android Gradle Plugin*，点 *Remind me later* 就行。
   - 如果提示缺少 *SDK Platform 35*，点提示里的 *Install* 链接。
5. **生成 APK**：菜单 *Build* → *Build App Bundle(s) / APK(s)* → *Build APK(s)*。完成后右下角会出现 *APK(s) generated successfully*，点 *locate*，就能看到 `app-debug.apk`（位置：`app/build/outputs/apk/debug/`）。

## 二、装到手机

1. 把 `app-debug.apk` 传到手机：用 WhatsApp / Telegram 发给自己，或者放进 Google Drive，或者用 USB 线复制。
2. 在手机上点这个文件安装。如果提示「不允许安装未知来源的应用」，点「设置」，允许这个来源（例如 Chrome、WhatsApp、文件管理），再返回点安装。
3. 如果 Google Play Protect 提示「未知开发者」，点「仍要安装」（这是你自己编译的 App）。

## 三、第一次打开要设置的

1. 打开 **绵羊账目本 → 设置 → 开启通知读取**，在列表里找到 绵羊账目本，打开开关。
2. **开关是灰色的，或提示「受限设置」？**（Android 13 以后自己安装的 App 都会这样）
   手机「设置 → 应用 → 绵羊账目本」→ 右上角「⋮」→「允许受限设置」（Allow restricted settings）→ 验证指纹或密码 → 再回去打开通知读取。App 里「开不了？」按钮也有同样的步骤。
3. **选择要监听的 App**：确认 TNG 和你的银行 App 已经勾上。如果你的银行卡消费是用**短信**通知的，把「信息 / Messages」也勾上。
4. **小米、OPPO、vivo、华为等手机**：把 绵羊账目本的电池设成「无限制」，并允许「自启动」，不然后台可能收不到通知。
5. **测试**：设置 →「模拟一条通知」，然后去「待确认」看有没有出现。之后用 TNG 付一笔小钱，看看真实通知能不能认出来。

> TNG 和各家银行的通知写法我没法提前看到。如果有通知没认出来，在「待确认 → 最近收到的通知」里能看到原文，截图发给 Claude 就能调整。

## 四、把网页版的数据搬过来

网页版「设置 → 下载备份」→ 把备份文件传到手机 → 安装版「设置 → 从备份恢复」。

## 五、不想装 Android Studio？用 GitHub 自动编译

1. 注册一个免费的 GitHub 账号，新建一个仓库（Repository），可以设成 Private。
2. 把解压后的 `RMBook-Android` 文件夹里的**所有内容**（包括隐藏的 `.github` 文件夹）传上去：可以在网页上拖进去，也可以用 `git push`。
3. 打开仓库的 *Actions* 页面，等「Build APK」跑完（大约 5 分钟，变成绿色勾）。
4. **在手机上下载**：手机浏览器打开 `https://github.com/你的账号/仓库名/releases/latest`（私有仓库要先登录 GitHub），点 `RMBook.apk` 下载，下载完点开安装。

---

技术说明：Android 8.0（API 26）以上可用；界面是 `app/src/main/assets/index.html`（和网页版同一份），原生部分在 `app/src/main/java/com/rmbook/app/`；通知读取用 `NotificationListenerService`，只读取你勾选的 App，App 里的代码不会把数据发到任何地方。

## v5 更新
- 名字改为「绵羊账目本」，金额统一显示 MYR。
- 新图标（钱包 + 硬币 + 小芽），支持安卓 13 的主题图标；打开 App 时有开场动画。
- 每晚 8 点（可改时间）：当天还有待确认的交易时，弹一条通知提醒。点通知直接打开「待确认」。
- 新外观：钱包青、绵羊奶油、活力黄、黑白极简、薄荷、毛玻璃；新图标风格：实心圆标、圆圈描边、可爱 Emoji。
- 「待确认」和「设置」页面不再显示右上角的月份切换。
- 签名固定：以后的版本可以直接覆盖安装，记录不会丢。

## 1.01.00 起：App 内自动更新
- 版本号写在 `app/version.properties`（格式 1.xx.xx）。改了版本号再 push，编译好后会自动发到公开仓库 `Kai706/SheepBook-Releases`（只放安装包，不放代码）。
- 手机上的 App 每 6 小时检查一次；连着 Wi-Fi 会先下载好，再问你要不要安装。也可以在「设置 → 版本与更新」手动检查。
- 一次性设置（在 Mac 终端）：
  ```
  gh repo create Kai706/SheepBook-Releases --public --add-readme --description "绵羊账目本安装包"
  cd ~/KM_Own_project && gh secret set RELEASE_TOKEN --body "$(gh auth token)"
  ```
- 手动下载最新版：https://github.com/Kai706/SheepBook-Releases/releases/latest/download/RMBook.apk
