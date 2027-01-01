# Nexus 7（2013 Wi-Fi）のROM

- **機種とOSを別々に確認する。** Wi-Fi版とLTE版を `ro.product.device` で区別する。旧 `flo` のビルドではフィンガープリントと実行中のAndroidが食い違った。OSの判定には `ro.build.version.release` と `ro.build.version.sdk` を使う。
- **`flo` の実機に `flox` のレイアウトを仮定しない。** `p30=userdata` の実機では、`p30=vendor`・`p31=userdata` を前提にした手順をそのまま使えない。`/proc/partitions` とブロックデバイスの `by-name` で用途を、`/sys/class/block/mmcblk0pN/{start,size}` で境界を確認し、配布ZIPの要件と照合する。コードネームや `userdata` の容量だけの一致で判断しない。
- **移行の前に復元方法を確かめる。** 現ROMで時計と電源制御が動くなら、先に不要なサービスをユーザー単位で可逆的に無効化する。再パーティションする場合は、ユーザーデータ、GPT、`persist`／EFSと復元手順を確保する。純正イメージの書き戻しでGPTまで戻るとは限らない。
- **描画とタッチが同時に崩れたら、アプリとROMを分けて調べる。** retiredtab版LineageOS 22.2の `flo` では、`RenderThread` のクラッシュ対策でソフトウェア描画にしても、バッファ確保が失敗した。`/vendor/lib/hw/gralloc.msm8960.so` と `/vendor/lib/libmemalloc.so` のラベルを `u:object_r:same_process_hal_file:s0` に直すと、SELinux Enforcingのまま描画とタッチが復帰した。同じ症状が出たらログと実ラベルを照合し、ROM更新後にも再確認する。
- **パッチ日付だけで保護状態を判断しない。** 非公式ビルドでは、システムとベンダーのパッチ、署名鍵、ストレージ暗号化、USB ADBのホスト認証を個別に確認する。ストレージやADBの保護が弱い端末に個人アカウントや長期トークンを置かない。
