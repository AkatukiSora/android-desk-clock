# APKのビルド

ビルドにはAndroid SDK Platform 28、Android SDK Build Tools、JDKを使います。Eclipse Java Compiler を使う場合は `ECJ_JAR` を指定します。

リポジトリのルートで、既存端末と同じ署名鍵を指定して実行します。

```sh
ANDROID_JAR="$ANDROID_HOME/platforms/android-28/android.jar" \
BUILD_TOOLS="$ANDROID_HOME/build-tools/35.0.0" \
APK_KEYSTORE="/path/to/desk-clock.p12" \
./build.sh
```

出力は `build/desk-clock.apk` です。更新に必要な署名鍵はワークスペースの外に保管してください。

**次の手順:** [端末にインストールしてADBで登録](../setup/device-owner.md#adbで登録) · [GitHub Releasesで配布](release.md) · [ドキュメント一覧](../README.md)
