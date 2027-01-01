# Nexus 7（2013 Wi-Fi）のパーティションとROM

## 実機を識別する

- 検証機は 16 GB・RAM 2 GB・32ビットARMの `Nexus 7 2013`、製品 `razor`、端末 `flo`。LTE版とは区別する。
- 実機では Android 9（API 28）、`ro.build.flavor=aosp_flo-userdebug`、`ro.lineage.version` は空だった。`ro.build.fingerprint` に Android 6.0.1 と出ても、実行中のAndroidバージョンは `ro.build.version.release` と `ro.build.version.sdk` で判断する。
- `/proc/partitions` と `/dev/block/platform/*/by-name` でパーティション番号と用途を照合し、`/sys/class/block/mmcblk0pN/start` と `size` で境界を採る。端末によってブロック名が違うので読み替える。

## `flo` と `flox` の差を照合する

| 項目 | この実機 | 公式 `flox` 用の16 GB Toshiba再パーティション手順 |
| --- | --- | --- |
| `system` | `p22` 約1.35 GiB | `p22` 約1.46 GiB |
| `cache` | `p23` 20 MiB | `p23` 約73 MiB |
| `vendor` と `userdata` | `p30=userdata`、`p31` なし | `p30=vendor`、`p31=userdata` |

実機の `userdata` の大きさはToshiba純正レイアウトの値と一致したが、`system` と `cache` の境界は純正とも異なった。`userdata` のサイズやコードネームが一致するだけでは、パーティション表全体が一致したとは判断しない。公式手順で配布するZIPの該当スクリプトを展開して読み、実行前に境界を比較する。

## ROM移行の判断

- 現ROMで負荷・復帰・電源操作を確認する。実機は当初Android 9のまま運用し、Google系アプリからの通知を解消するため後からGAppsなしのLineageOS 22.2へ移行した。
- [公式 `flox` の端末情報](https://wiki.lineageos.org/devices/flox/) では、LineageOS 18.1（Android 11）はメンテナンス終了。試すならGAppsなしを比較候補にし、入手元・ビルド方法・リカバリー・パーティション要件を確認する。
- 消去や再パーティションを行う前に、ユーザーデータ、現在のGPT、`persist`／EFS、元に戻す手順を確保する。[公式インストール手順](https://wiki.lineageos.org/devices/flox/install/) と [Googleの純正 `razor` イメージ](https://developers.google.com/android/images#razor) を参照する。純正イメージの書き込みだけでGPTが元に戻ると仮定しない。

## LineageOS 22.2への移行結果

- [retiredtab配布の2026-12-09 `flo` ZIP](https://sourceforge.net/projects/retiredtab/files/Nexus%207%202013/22.2/) を使用。作者指定の `TWRP 3.7.0_9-1_followmsi` と [ipdev版REPIT](https://xdaforums.com/t/tool-unofficial-port-repit-for-nexus-7-2013-deb-flo.4237183/) を使い、`/system` を1,380から1,504 MiBへ拡張した。`userdata` は引き続き `p30`。転送後もROMのSHA-256を照合した。
- 初回起動は約199秒。Android 15、システムパッチ `2026-12-01`、ベンダーパッチ `2016-08-05`、SELinux Enforcing。配布ROMは公開テスト鍵署名、ストレージ暗号化は非対応、USB ADBはホスト認証なし。無線デバッグはオフだった。Play開発者サービス、Playストア、Google Services Frameworkがないことを確認した。
- アプリが `RenderThread` でクラッシュし、ソフトウェア描画に切り替えても画面バッファの確保に失敗した。`/vendor/lib/hw/gralloc.msm8960.so` と `/vendor/lib/libmemalloc.so` のラベルを、リカバリーで `u:object_r:same_process_hal_file:s0` に直すと描画とタッチが復帰した。SELinuxを無効化する必要はなかった。ROMを更新したら、この2ファイルの実ラベルと動作を再確認する。
- 時計をホーム兼Device Ownerにし、スクリーンセーバー、印刷サービス2件、USBウェブカメラをユーザー0で無効化。Trebuchetはパッケージを残してプロセスだけ終了した。同じ時計画面で各4サンプルを採った使用RAMの中央値は 773 → 762 MiB。変更直後はCPUカウンターが区間中に不連続になったため、大きなCPU削減は確認できなかった。
- Android 15でも45秒テストで実際に画面が `OFF` になり、自動点灯後は時計が前面に戻った。時計アプリの再起動ボタンから約71秒で、画面操作なしで時計へ復帰した。
- この `flo` ビルドは[配布元がOTA非対応と明記](https://xdaforums.com/t/unofficial-rom-alpha-lineageos-22-2-for-nexus-7-2013-wifi-flo-only-dec-9-2026.4761325/)しており、検証機に LineageOS Updater はない。置き時計の「ROMを確認」は配布状況のみ確認する。更新時は `flo` 用ZIPとSHA-256を配布元で確認し、バックアップを確保してから作者指定のTWRPと手順を使用する。
