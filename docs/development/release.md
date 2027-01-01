# APKと登録用QRをリリースする

1. [`AndroidManifest.xml`](../../AndroidManifest.xml) の `versionCode` を増やし、`versionName` を新しい版にします。[既存端末と同じ鍵でAPKをビルド](build.md)します。
2. 対象コミットをGitHubに反映し、`v<versionName>` のタグでリリースを用意します。APKのアセット名は `desk-clock-<versionCode>.apk` にします。
3. [登録用QRを生成](#登録用qrを生成する)し、PNGとJSONをAPKと同じリリースに添付します。
4. 3ファイルが揃ってから通常リリースとして公開し、最新版の [QRのダウンロード先](https://github.com/AkatukiSora/android-desk-clock/releases/latest/download/desk-clock-provisioning.png) が新しいPNGを返すことを確認します。

[アプリの更新確認](../usage/updates.md#アプリを更新する)と[DPC登録ページのQR](../setup/device-owner.md#qrコードで登録)は、どちらも最新の通常リリースを参照します。APKのインストール前には、GitHubで配信されたファイルのSHA-256、パッケージ名、バージョン、および既存APKと同じ署名者であることを確認します。

## 登録用QRを生成する

Python 3 と `qrencode` を使います。署名済みAPKと、そのAPKを公開する**バージョン固定のダウンロードURL**を渡します。`VERSION_NAME` と `VERSION_CODE` は配布するAPKの値に置き換えてください。

```sh
python3 tools/provisioning-qr.py build/desk-clock.apk \
  https://github.com/AkatukiSora/android-desk-clock/releases/download/vVERSION_NAME/desk-clock-VERSION_CODE.apk
```

出力は `build/desk-clock-provisioning.png` と `build/desk-clock-provisioning.json` です。QR内のURLとSHA-256は配布するAPKを指すため、APKを再ビルドしたり配布URLを変えたりした場合は作り直してください。案内ページ側は `releases/latest/download/desk-clock-provisioning.png` を使うので、版ごとの書き換えは不要です。

[ドキュメント一覧](../README.md)
