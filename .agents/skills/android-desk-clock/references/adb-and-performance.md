# ADBと負荷測定

## USBには見えるのにADB一覧が空

1. `lsusb`、`adb devices -l`、`adb server-status` を確認する。USBノードの権限と既存のADBクライアントも確認する。`unauthorized` の場合は端末でデバッグ接続を承認する。
2. Nexus 7の実機ではUSBノードにユーザーのアクセス権があり、既存のADBサーバーの `NATIVE` バックエンドだけが端末を列挙できなかった。別ポートの `LIBUSB` で接続できた。

   ```sh
   ADB_LIBUSB=1 adb -P 15037 start-server
   adb -P 15037 devices -l
   adb -P 15037 server-status
   # 終了時は自分で起動したサーバーだけ停止する
   adb -P 15037 kill-server
   ```

以降の例は既定ポートで記載している。別ポートで接続した場合は各 `adb` に同じ `-P` を付ける。複数端末がある場合は対象を `-s` で明示する。

## 計測する項目

| 見たいもの | コマンドの例 |
| --- | --- |
| ROMとハードウェア | `adb shell getprop ro.product.device`、`ro.build.version.sdk`、`ro.build.flavor`、`ro.lineage.version` |
| 時計が前面にあるか | `adb shell 'dumpsys window \| grep mCurrentFocus'` |
| Java／ネイティブクラッシュ、ANR、プロセス終了 | `adb logcat -b crash -d`、`adb logcat -b events -d` の `am_crash`、`am_anr`、`am_kill`、`am_proc_died` を対象パッケージで照合 |
| 端末再起動とアプリ終了の区別 | `adb shell cat /proc/sys/kernel/random/boot_id`、`adb shell uptime` |
| CPU、メモリ、ストレージ | `adb shell top -b -n 1`、`adb shell cat /proc/stat`、`adb shell dumpsys meminfo`、`adb shell cat /proc/diskstats` |
| 実際の点灯 | `adb shell dumpsys power` の `Display Power: state=` と `mWakefulness=` |

同じ表示・給電・設定で **無効 → 有効 → 無効** の順に計測し、前面パッケージと起動経過時間を記録する。CPUは `/proc/stat` の差分で idle と iowait を除いた稼働時間を総時間で割る。I/O待ちは別に記録する。RAMは複数サンプルの中央値、eMMCは対象ブロックデバイスの書き込みセクター数の差分で比較する。起動や再有効化直後のアプリ最適化（`dex2oat`）と定常負荷を混同しない。

## 可逆的に切り分ける

本機ではPlayストア `com.android.vending` とGoogle Play開発者サービス `com.google.android.gms` を `adb shell pm disable-user --user 0 パッケージ名` で比較した。元の状態を記録してから変更する。元が既定状態なら `pm default-state --user 0` で戻す。

- 旧時計 `com.miz.clocklike.trial` は両方を止めると `com.pairip.licensecheck.LicenseActivity` が前面に出た。Google系サービスを削る比較では、依存のない時計を使う。
- Device Health Services `com.google.android.apps.turbo` はPlay開発者サービスの有効化を通知した。通知元を `dumpsys notification` で確認してから無効化した。
- Nexus 7で新時計を表示した短時間の比較では、Play系2サービスの有効時は RAM 874 MiB／CPU 49.2%、2回目の無効時は 612 MiB／36.3%。再有効化直後を含み、長期の平均や電池寿命を示さない。
