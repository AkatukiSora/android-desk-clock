# APKと登録用QRをリリースする

| 種別 | 作成条件 | アプリID | 配布 |
| --- | --- | --- | --- |
| 正式版 | `main` に含まれるコミットに、前の正式タグより新しい `vX.Y.Z` タグを付ける | `dev.sora_lab.deskclock` | GitHub Release。APKとDPC登録用QR |
| RC | `main` の更新でアプリ本体またはビルドスクリプトが変わる | `dev.sora_lab.deskclock.rc` | GitHubプレリリース。APKのみ |
| PRプレビュー | `main` 向けPRを作成・更新・再オープンする | `dev.sora_lab.deskclock.pr42`（PR #42の場合） | 署名ワークフローのActions成果物 |

正式版のバージョンはGitタグで管理します。[公開ワークフロー](../../.github/workflows/release.yml) は、タグのバージョンが `main` 上の直近の正式タグより大きく、タグ先がその正式タグのコミットより先に進んでいることを確認します。同じコミットへの付け直し、前のコミットへのタグ付け、`main` 外のコミットは拒否します。

`versionName` はタグから `v` を除き、コミットIDを付けた値です。`versionCode` は `X × 1,000,000 + Y × 1,000 + Z` で算出します（各 `Y` と `Z` は `0..999`、結果は `1..2,100,000,000`）。たとえば `v2.0.0` は `2000000` です。ワークフローは `desk-clock-v2-<versionCode>.apk`、PNG、JSONを下書きに添付してから公開します。[v1からv2に移行する場合](v2-release-notes.md)は新規インストールが必要です。

RCは、`main` の更新前後で `src/`、`res/`、`AndroidManifest.xml`、`build.sh` のいずれかに差分がある場合に発行します。RenovateによるActionsの依存更新や文書の変更だけでは発行しません。対象コミットから到達できる最新の正式タグを基準に `v1.9.0-rc.12` のように命名します。旧タグ `v1.9` は `v1.9.0` として扱い、連番には公開ワークフローの実行番号を使うため欠番があり得ます。

時計の **バージョン情報** にはビルド対象を示す12桁のコミットIDが付きます（例: `v2.0.0+abc123def456`）。[PRプレビューのビルド](../../.github/workflows/preview.yml) は元のタグに依存せず、`pr.42+abc123def456` のようにPR番号とPRの先端コミットを表示します。

APKは [署名ワークフローの実行結果](https://github.com/AkatukiSora/android-desk-clock/actions/workflows/sign-preview.yml) の成果物 `desk-clock-pr-<PR番号>` から取得します。署名ワークフローは `main` 上で実行され、PRコードを実行せずに未署名APKを照合してから署名します。PRごとのアプリIDと固定のプレビュー鍵で、同じPRの新版を上書きしつつ、別PRの版を併置できます。以前の一時鍵で入れたプレビューを初めて固定鍵版に切り替えるときだけ、同じPRの旧版をアンインストールしてください。

### 初回の署名設定

1. 正式版・RC・PRプレビューの **ECDSA P-384（`secp384r1`）** のPKCS#12鍵を別々に作成します。エイリアスは `deskclock` とし、復旧用のバックアップを安全に保管します。[公開鍵と署名証明書のフィンガープリント](signing.md)で配布物を照合できます。
2. GitHubの `android-release` 環境を正式タグに、`android-rc` と `android-preview` 環境を `main` ブランチに制限します。各環境に、その系統の `APK_KEYSTORE_BASE64`（PKCS#12のBase64）と `APK_KEYSTORE_PASSWORD` を登録します。PRで動くビルドワークフローに署名用シークレットは設定しません。

[アプリの更新確認](../usage/updates.md#アプリを更新する)と[DPC登録ページのQR](../setup/device-owner.md#qrコードで登録)は、どちらも最新の通常リリースを参照します。

## GitHub Actionsの依存を更新する

[Renovateの設定](../../.github/renovate.json)は、ActionsのコミットSHA固定を維持し、更新をPRで提案します。PRプレビューを確認してから手動でマージします。初回は [Mend Renovate](https://github.com/apps/renovate) をこのリポジトリで有効にしてください。

## 登録用QRを生成する

Python 3 と `qrencode` を使います。署名済みAPKと、そのAPKを公開する**バージョン固定のダウンロードURL**を渡します。`VERSION_NAME` と `VERSION_CODE` は配布するAPKの値に置き換えてください。

```sh
python3 tools/provisioning-qr.py build/desk-clock.apk \
  https://github.com/AkatukiSora/android-desk-clock/releases/download/vVERSION_NAME/desk-clock-v2-VERSION_CODE.apk
```

出力は `build/desk-clock-provisioning.png` と `build/desk-clock-provisioning.json` です。QR内のURLとSHA-256は配布するAPKを指すため、APKを再ビルドしたり配布URLを変えたりした場合は作り直してください。案内ページ側は `releases/latest/download/desk-clock-provisioning.png` を使うので、版ごとの書き換えは不要です。

[ドキュメント一覧](../README.md)
