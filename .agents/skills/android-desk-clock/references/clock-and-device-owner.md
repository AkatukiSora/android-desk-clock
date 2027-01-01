# 時計アプリと端末管理

## 実装と登録

- 置き時計だけなら、ネイティブ画面1枚と分単位の時刻更新で始める。画面表示中は `FLAG_KEEP_SCREEN_ON`。夜間にバックライトまで消すなら黒い画面で代用せず、給電時の `STAY_ON_WHILE_PLUGGED_IN` も確認する。
- 旧来のDevice Adminは `force-lock` ポリシーで `lockNow()` を使える。アプリから端末を再起動し、既定のホームとキオスクを管理する構成はDevice Ownerにする。
- DPCと時計を同一APKにし、`DeviceAdminReceiver` と `CATEGORY_HOME` を宣言する。起動後にホームとして戻るよう `addPersistentPreferredActivity()` でホームを指定する。必要なときだけ `setLockTaskPackages()` と `startLockTask()` を使い、設定画面から解除できることを確認する。
- `ManagedProvisioning` がインストールされていても、初期セットアップにQR読み取りの入口があるとは限らない。GAppsなしの retiredtab版 `flo` ではセットアップの実体が `com.android.provision` で、QR画面がない。そこではADBで登録する。
- ICSx⁵の電池最適化は、検証したLineageOS 22.2でアプリのパッケージを指定したAndroidの確認ダイアログから変更できる。既に対象外ならダイアログは不要。許可・拒否の判定は、ダイアログ終了後の `isIgnoringBatteryOptimizations()` で行う。
- 現行 `flo` ROMをAndroid設定から初期化するとUSBデバッグも無効になる。ADBで再登録する前に、端末で初期セットアップとUSBデバッグの再有効化を行い、アカウントを追加する前に `dpm list-owners` で旧登録がないことを確認する。
- Android 15ではDPCのホーム固定を解除しても、時計が標準のホームアプリに残ることがある。Androidのホーム設定で別のホームを選び、実際のホーム起動先を確認する。
- Android 15ではDevice Ownerの記録が消えてもアクティブな管理者の解除がまだ進行中のことがある。時計自身のアンインストールには両方の解除が必要なので、アクティブ管理者から外れたことも確認してから標準の削除確認を開く。

## 消灯と再点灯を別々に検証

1. `lockNow()` で消灯し、USB給電中でも `dumpsys power` が `Display Power: state=OFF` になることを確認する。
2. 日時指定は `AlarmManager.setExactAndAllowWhileIdle()` と `RTC_WAKEUP`、短い試験は `ELAPSED_REALTIME_WAKEUP` を使った。アラームの配送と画面の点灯は別である。実機のAndroid 9では既存ホームに `setTurnScreenOn()` を設定しても、アラームは届くが画面は消えたままだった。
3. Android 9では、受信時に `SCREEN_BRIGHT_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP` を5秒だけ取得してホームを開くと点灯した。マニフェストに `WAKE_LOCK` が必要。この方式は新しいAndroidでは非推奨・制約があるため、別バージョンでは [PowerManagerの仕様](https://developer.android.com/reference/android/os/PowerManager) と実機を確認する。
4. 再起動、APK更新、時刻・タイムゾーン変更後に予約を張り直す。運用試験では消灯の直前と直後、点灯の直前と直後を採り、最後は時計が前面であることまで確認する。

## 無人復帰の確認

- 再起動前後の `boot_id` を比べ、画面入力なしで時計が前面に戻ることとDevice Ownerの保持を確認する。
- 時計プロセスの終了直後は、別のホームのタスクが前面に戻ることがある。前面パッケージと時計のPIDを両方確認する。対象アプリへの `am force-stop` は通常のプロセス終了の代用にしない。

## 予定の当日判定

- 終日はUTCの日付と終了日（含めない）、時間付きは端末のローカル日付と時刻で集計する。終日と時間付きが混在する試験には、日付をまたぐ予定と午前0時ちょうどに終わる予定も入れる。
