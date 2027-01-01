---
name: android-desk-clock
description: "Nexus 7置き時計の実機検証・障害対応・配布・文書整備に使う。ADB、電源制御、Device Owner・QR登録、APK更新、flo/floxのROMとパーティションに関する教訓を参照する。"
---

# Nexus 7置き時計の保守

- USB認識、ログ、負荷の切り分けは [ADBと負荷測定](references/adb-and-performance.md)。
- 初期登録、前面維持、消灯・点灯、再起動後の復帰は [時計アプリと端末管理](references/clock-and-device-owner.md)。
- ROMの選択、パーティション、描画異常は [Nexus 7のROM](references/nexus7-rom.md)。
- APKとQRの整合性、アプリ内更新の確認は [配布と更新](references/distribution.md)。
- 公開文書の編集や、確認した教訓の追記は [文書と教訓の整備](references/documentation.md)。

対象端末の現在の構成を確認し、別のROMの結果を一般化しない。
