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

## 置き時計の運用を終了する

置き時計がDevice Ownerかどうか不明な場合は、`adb shell dpm list-owners` で確認します。v2は `dev.sora_lab.deskclock/local.deskclock.ClockAdmin`、v1は `local.deskclock/.ClockAdmin` です。別のアプリがDevice Ownerとして表示された場合は、その端末の管理者に確認してください。

時計を長押しし、**端末管理** を開きます。

- **ホームだけ元に戻す:** **ホーム設定を解除** を選び、Android設定で今後使うホームを選びます。Device Ownerと消灯・点灯の予約は維持されます。
- **時計の運用を終了する:** **置き時計の運用を終了** を開き、**アプリを残す** か **削除する** を選びます。予約や画面固定の解除と、元の値が分かる端末設定の復元は自動で行います。その後、ホーム、画面ロック、給電中の画面設定のうち確認が必要な項目だけ、一つずつ案内します。**設定を開く** で Android の該当画面に移動し、時計に戻ったら **次へ** を選びます。ホームの切り替えで時計が閉じた場合は、時計を開き直して **端末管理 → 退役手順を続ける** を選びます。

必要な確認が済むと、最初の選択に従って自動で進みます。**アプリを残す** 場合は、端末管理を解除して通常の時計アプリに戻ります。**削除する** 場合は、端末管理の解除を確認した直後に Android のアンインストール確認が開きます。確認を閉じた場合は、**端末管理 → 退役手順を続ける** から再開できます。時計が端末を管理していない場合は、管理権限が必要な処理を飛ばします。

時計が変更前の給電中の画面設定を記録していれば、その値に戻します。旧版から切り替えた端末など、元の設定が分からない場合は **給電中の画面設定を見直す** からAndroid設定で選び直してください。ICSx⁵は別アプリなので、購読の停止やアプリの削除は必要に応じてICSx⁵側で行います。

v1.9・v2.0.0にはアプリ内の退役機能がありません。Device Ownerにしていない場合は、Androidの **設定 → アプリ → デフォルトのアプリ → ホームアプリ** で別のホームを選び、時計をアンインストールできます。Device Ownerの解除に対応していない版や端末では、必要なデータや再設定用の情報を控えたうえで、**設定 → システム → リセット オプション → すべてのデータを消去** を選びます。初期化するとWi-Fi設定、アプリのデータ、ICSx⁵の購読も消えます。

**関連:** [アプリの更新](../usage/updates.md#アプリを更新する) · [登録用QRの作り方](../development/release.md#登録用qrを生成する) · [ドキュメント一覧](../README.md)
