# 時計アプリと端末管理

## 実装と登録

- 置き時計だけなら、ネイティブ画面1枚と分単位の時刻更新で始める。画面表示中は `FLAG_KEEP_SCREEN_ON`。夜間にバックライトまで消すなら黒い画面で代用せず、給電時の `STAY_ON_WHILE_PLUGGED_IN` も確認する。ネットワーク権限、常駐サービス、外部ライブラリはこの実装では不要だった。
- 旧来のDevice Adminは `force-lock` ポリシーで `lockNow()` を使える。アプリから端末を再起動し、既定のホームとキオスクを管理する構成はDevice Ownerにする。
- DPCと時計を同一APKにし、`DeviceAdminReceiver` と `CATEGORY_HOME` を宣言する。起動後にホームとして戻るよう `addPersistentPreferredActivity()` でホームを指定する。必要なときだけ `setLockTaskPackages()` と `startLockTask()` を使い、設定画面から解除できることを確認する。
- 開発用の登録は、APKを入れてから `adb shell dpm set-device-owner local.deskclock/.ClockAdmin`。登録後に `adb shell dumpsys device_policy` で `Device Owner` を検証する。別の所有者や条件に合わないアカウントで拒否されたときは、[公式の開発用登録手順](https://developer.android.com/work/dpc/dedicated-devices/cookbook#dev-setup) に沿って進める。実機では既存アカウントを削除せず登録できたが、同じ結果を他のROMで前提にしない。
- QR登録は[初期セットアップが対応する端末](https://developer.android.com/work/dpc/dedicated-devices#provision)で使用する。署名済みAPKと固定ダウンロードURLから `tools/provisioning-qr.py` で生成する。現行のGAppsなし `flo` ROMは `com.android.provision` の初期化処理のみで、QRを開くセットアップ画面がないためADBで登録する。

## 消灯と再点灯を別々に検証

1. `lockNow()` で消灯し、USB給電中でも `dumpsys power` が `Display Power: state=OFF` になることを確認する。
2. 日時指定は `AlarmManager.setExactAndAllowWhileIdle()` と `RTC_WAKEUP`、短い試験は `ELAPSED_REALTIME_WAKEUP` を使った。アラームの配送と画面の点灯は別である。実機のAndroid 9では既存ホームに `setTurnScreenOn()` を設定しても、アラームは届くが画面は消えたままだった。
3. Android 9では、受信時に `SCREEN_BRIGHT_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP` を5秒だけ取得してホームを開くと点灯した。マニフェストに `WAKE_LOCK` が必要。この方式は新しいAndroidでは非推奨・制約があるため、別バージョンでは [PowerManagerの仕様](https://developer.android.com/reference/android/os/PowerManager) と実機を確認する。
4. 再起動、APK更新、時刻・タイムゾーン変更後に予約を張り直す。運用試験では消灯の直前と直後、点灯の直前と直後を採り、最後は時計が前面であることまで確認する。

## 無人復帰の実機例

- アプリの再起動操作から約52秒で `boot_id` が変わり、ADBから画面入力をせずに時計へ戻った。Device Ownerの設定も保持された。
- 時計のプロセスを強制終了したところ、旧ホームのタスクが残っていると旧ホームが前面に出た。旧ホームを `am force-stop` して時計をホームとして開き直したあと、時計のプロセスだけを再度終了すると約1秒で別PIDの時計が復帰した。対象アプリへの `am force-stop` は通常のプロセス終了とは異なるので、このテストで代用しない。
- USB給電中、15:37消灯・15:40点灯を確認した。一晩の連続運転、長時間の深いアイドル、完全放電後の復帰までは確かめていない。
