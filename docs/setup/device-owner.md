# DPCの設定（Device Owner登録）

置き時計をDPCとして登録すると、端末全体を管理する **Device Owner** として、既定ホームの設定や予約消灯・点灯、再起動を扱えます。同じアプリIDで更新する場合は再登録不要です。v1からv2に切り替える場合は[移行時の注意](../development/v2-release-notes.md)を先に読んでください。

| 端末 | 登録方法 |
| --- | --- |
| 新品または初期化済みで、初期セットアップに管理端末向けQR読み取りがある | [QRコードで登録](#qrコードで登録) |
| 現行のGAppsなしのNexus 7 `flo` ROMなど、初期セットアップにQR読み取りがない | [ADBで登録](#adbで登録) |

## QRコードで登録

[![最新版の置き時計DPC登録用QRコード](https://github.com/AkatukiSora/android-desk-clock/releases/latest/download/desk-clock-provisioning.png)](https://github.com/AkatukiSora/android-desk-clock/releases/latest/download/desk-clock-provisioning.png)

[最新版の登録用PNGを直接開く](https://github.com/AkatukiSora/android-desk-clock/releases/latest/download/desk-clock-provisioning.png)

1. 登録する端末とは別の画面で、上のQRコードを開きます。
2. 登録する端末の初期セットアップの「ようこそ」画面で、同じ場所を6回タップします。
3. 案内に従ってネットに接続し、QRコードを読み取ります。端末全体を管理する旨の案内を確認し、セットアップを完了します。
4. 置き時計を開き、[登録後の設定](#登録後の設定)へ進みます。

Wi-Fiの認証情報は、端末の初期セットアップ画面で入力します。QR読み取り画面が開かない端末では、[ADBで登録](#adbで登録)してください。

## ADBで登録

1. [最新版APK](https://github.com/AkatukiSora/android-desk-clock/releases/latest)をダウンロードするか、[APKをビルド](../development/build.md)します。
2. USBデバッグを有効にし、`adb devices -l` に対象端末が出ることを確認します。一覧に出ない場合は、[ADB接続の診断](../../.agents/skills/android-desk-clock/references/adb-and-performance.md#usbには見えるのにadb一覧が空)を参照してください。
3. 以下を実行します。`PATH_TO_APK` は手元のAPKファイルのパスに置き換えます。

   ```sh
   adb install -r PATH_TO_APK
   adb shell dpm set-device-owner dev.sora_lab.deskclock/local.deskclock.ClockAdmin
   adb shell dpm list-owners
   adb shell am start -n dev.sora_lab.deskclock/local.deskclock.ClockActivity
   ```

   インストールがストリーミング転送エラーで失敗する場合は `adb install --no-streaming -r PATH_TO_APK` を使います。`dpm list-owners` が使えない端末では `adb shell dumpsys device_policy` で Device Owner を確認できます。

別のDevice Ownerや登録条件に合わないアカウントがあると、登録は拒否されます。新しく専用機を用意する場合は、アカウントを追加する前に[Androidの開発用登録手順](https://developer.android.com/work/dpc/dedicated-devices/cookbook#dev-setup)に沿って登録してください。

## 登録後の設定

時計を長押しし、 **端末管理 → 時計をホームに設定** を選びます。ホーム操作で時計に戻ることを確認してください。明るさ、消灯・点灯、画面固定の設定は[時計の使い方](../usage/clock.md#画面電源と端末管理)を参照してください。

**関連:** [アプリの更新](../usage/updates.md#アプリを更新する) · [登録用QRの作り方](../development/release.md#登録用qrを生成する) · [ドキュメント一覧](../README.md)
