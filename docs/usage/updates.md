# アプリとROMの更新

アプリと対象ROMの配布状況は、初回と以後およそ1日1回、ネット接続時にバックグラウンドで確認します。見つかると時計画面に「更新あり」が出ます。時計を長押しして **更新** を開くと、最後に確認した時刻を見られます。

## アプリを更新する

**更新 → アプリを確認** から [GitHub Releases](https://github.com/AkatukiSora/android-desk-clock/releases/latest) の通常リリースを確認します。[Device Owner登録済み](../setup/device-owner.md)の端末では、**ダウンロードして更新** を選ぶと署名確認後にインストールされます。確認だけではダウンロードやインストールは始まりません。

v2.0.0・v2.1.0でアプリ内更新が失敗する場合は、[最新の正式版APK](https://github.com/AkatukiSora/android-desk-clock/releases/latest)の[署名を確認](../development/signing.md)し、`adb install --no-streaming -r APKファイル` で上書きしてください。同じ署名の正式版への上書きでは、設定やDevice Owner登録を引き継ぎます。

v1からv2への移行はアプリ内更新の対象外です。[v2への移行時の注意](../development/v2-release-notes.md)に従って新規インストールしてください。RCとPRプレビューのAPKも、それぞれの配布元から手動でインストールします。

## ROMの配布状況を確認する

**更新 → ROMを確認** は、Nexus 7（2013 Wi-Fi、`flo`）向けの [retiredtab版 LineageOS 22.2](https://sourceforge.net/projects/retiredtab/files/Nexus%207%202013/22.2/) の配布を確認します。[このROMはOTAに対応していません](https://xdaforums.com/t/unofficial-rom-alpha-lineageos-22-2-for-nexus-7-2013-wifi-flo-only-dec-9-2026.4761325/)。更新する場合は、配布元の手順に従って `flo` 用ZIPとSHA-256を確認し、バックアップを確保してからTWRPで適用します。

**関連:** [時計の使い方](clock.md) · [APKとQRのリリース手順](../development/release.md) · [ドキュメント一覧](../README.md)
