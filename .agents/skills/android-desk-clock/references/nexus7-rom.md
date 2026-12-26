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

- 現ROMで負荷・復帰・電源操作を確認する。実機は時計ホームとDevice Ownerで要件を満たしたので焼き替えていない。ROM間の性能比較は未実施。
- [公式 `flox` の端末情報](https://wiki.lineageos.org/devices/flox/) では、LineageOS 18.1（Android 11）はメンテナンス終了。試すならGAppsなしを比較候補にし、入手元・ビルド方法・リカバリー・パーティション要件を確認する。
- 消去や再パーティションを行う前に、ユーザーデータ、現在のGPT、`persist`／EFS、元に戻す手順を確保する。[公式インストール手順](https://wiki.lineageos.org/devices/flox/install/) と [Googleの純正 `razor` イメージ](https://developers.google.com/android/images#razor) を参照する。純正イメージの書き込みだけでGPTが元に戻ると仮定しない。
