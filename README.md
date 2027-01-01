# Nexus 7 置き時計

Nexus 7（2013、Wi-Fi、`flo`）用の時計ホームです。時刻は分単位で更新し、外部ライブラリや常駐サービスを使いません。

別の端末へ応用する手順は [Android置き時計スキル](.agents/skills/android-desk-clock/SKILL.md) にまとめています。

検証機は Android 9 から LineageOS 22.2（Android 15、GApps なし）へ移行しました。[ROM移行時の実機記録](.agents/skills/android-desk-clock/references/nexus7-rom.md#lineageos-222への移行結果)を参照してください。

## 端末での操作

- 時計を長押しして設定を開きます。「画面・電源」で明るさと消灯・点灯、「表示する情報」で天気・カレンダー・RSS、「端末管理」で再起動・ホーム設定・画面固定を操作できます。
- 「天気の地域を設定」で地名を検索し、候補を選ぶと、屋外の天気・気温・湿度、今日の最高／最低気温と最大降水確率、今後3時間の最大降水確率が出ます。地域を選ぶまで自動通信しません。時計が前面にある間は30分ごとに更新し、通信できないときは前回のデータと取得時刻を表示します。「天気を更新」で手動更新、「天気を非表示」で選択の解除ができます。
- 今後3時間の時間帯に 0.1 mm 以上の予報があれば、雨や雪が見込まれる最初の時間帯も表示します。天気データは [Open-Meteo](https://open-meteo.com/) の [非商用API](https://open-meteo.com/en/terms) を使用しています。気温・湿度は表示時に丸めています。地名の検索語と、選んだ地域の座標は取得時にOpen-Meteoへ送信されます。GPSや位置情報権限は使いません。
- 「カレンダー」→「予定を表示」で、Androidのカレンダーにある**次の予定1件と開始までの時間**を表示します。対象は今日を含む7日間です。予定の読み取りを許可するまでカレンダーにはアクセスしません。
- 「予定を追加」で、開始時刻とタイトルを端末内の「置き時計」カレンダーに保存できます。所要時間は1時間です。時計に表示された自分で追加した予定は、タップして削除できます。このアプリ自体は予定をサーバーへ同期しません。他アプリがAndroidに同期したカレンダーは読み取り対象になり、時計からは削除しません。
- 「RSSニュース」で HTTPS の RSS 2.0 または Atom の配信URLを1つ設定すると、配信順で最大2件の見出しが表示されます。表示中は30分ごとに取得し、取得できないときは前回の見出しと取得時刻を残します。同じURLを保存すると手動で更新でき、「ニュースを非表示」で設定と取得済みデータを消去できます。
- 天気とRSSは、起動直後などインターネット接続がまだ確認できない間は「ネット接続待ち」と表示し、取得済みデータがあればそのまま表示します。接続が確認されると、更新が必要なデータを自動取得します。
- 「更新」→「アプリを確認」で [GitHub Releases](https://github.com/AkatukiSora/android-desk-clock/releases) の最新版を確認できます。Device Owner 設定済みの端末では、ダウンロードと署名確認の後、そのままアプリを更新できます。v1.6以前からは一度だけ同じ鍵で署名した v1.7 以降の APK を上書きインストールしてください。
- アプリと対象ROMの更新は、初回と以後およそ1日1回、インターネット接続時にバックグラウンドで確認します。新しい版が見つかると時計に「更新あり」が表示され、設定の「更新」で最終確認時刻を見られます。確認だけではダウンロードやインストールは始まりません。
- 検証機の「更新」→「ROMを確認」は、retiredtab の `flo` 用 LineageOS 22.2 の配布状況を確認します。このROMはOTAに対応していないため、ROM本体は配布元の手順に従ってTWRPで更新します。
- 「時計をホームに設定」を押すと既定のホームになり、再起動後も時計が開きます。この操作で Android の「充電中はスリープしない」を無効にし、画面ロックが設定されていなければロック画面も無効にします。時計が表示されている間は独自に画面を点灯し続けます。
- 「時刻指定で消灯・点灯」の初期値はオフです。時刻の初期値は 23:00 と 07:00。オンにすると次の設定時刻で動作します。「45秒の消灯テスト」で短時間の確認ができます。
- 画面固定中も長押しで設定を開き、「画面固定を解除」で通常の操作に戻れます。

## QRコードで端末を登録する

QR登録に対応する初期セットアップ画面がある、新品または初期化済みのAndroid端末で使えます。

1. 別の画面で [v1.8.2 の登録用QRコード](https://github.com/AkatukiSora/android-desk-clock/releases/download/v1.8.2/desk-clock-provisioning.png) を開きます。
2. 登録する端末の「ようこそ」画面で同じ場所を6回タップし、初期セットアップの案内に従ってネットに接続し、QRコードを読み取ります。
3. 端末管理の案内を確認してセットアップを完了します。時計を既定のホームにする場合は、時計を開いて **長押し → 端末管理 → 時計をホームに設定** を選びます。

QRコードは、置き時計を **Device Owner（端末全体の管理者）** にするためのものです。Wi-Fiの認証情報は含めません。現行のNexus 7用 GAppsなしの `flo` ROM にはQRを読み取る初期セットアップ画面がないため、下記のADB登録を使ってください。すでに登録済みの端末は再登録不要です。

## APK のビルドとADB登録

Android SDK Platform 28 と Build Tools（実機でのビルドは 35.0.0）を使います。署名鍵は同じアプリを更新するときにも必要なため、ワークスペースの外に保管してください。JDK の `javac` の代わりに、`ECJ_JAR` で Eclipse Java Compiler の JAR も指定できます。

```sh
ANDROID_JAR="$ANDROID_HOME/platforms/android-28/android.jar" \
BUILD_TOOLS="$ANDROID_HOME/build-tools/35.0.0" \
APK_KEYSTORE="$HOME/.local/share/nexus-desk-clock/desk-clock.p12" \
./build.sh

adb install -r build/desk-clock.apk
adb shell dpm set-device-owner local.deskclock/.ClockAdmin
adb shell am start -n local.deskclock/.ClockActivity
```

`dpm set-device-owner` は、端末に別の Device Owner や登録条件を満たさないアカウントがあると拒否されます。初期化済みの専用端末で設定する場合は、先にアカウントを追加せず、[Android の開発用登録手順](https://developer.android.com/work/dpc/dedicated-devices/cookbook#dev-setup)に沿って登録してください。

### アプリの更新版を配布する

`AndroidManifest.xml` の `versionCode` を増やし、既存端末と同じ鍵でビルドします。GitHub に対象コミットを反映し、`v<versionName>` の通常リリース（例: `v1.7`）に `desk-clock-<versionCode>.apk`（例: `desk-clock-8.apk`）という名前でAPKを添付します。[最新の通常リリース](https://github.com/AkatukiSora/android-desk-clock/releases/latest) がアプリの確認先です。アプリは配信時のSHA-256、パッケージ名、バージョン、インストール済みAPKと同じ署名者であることを確認します。

登録用QRを配布するときは、Python 3 と `qrencode` を使って、署名済みAPKと同じリリースの固定URLから生成します。

```sh
python3 tools/provisioning-qr.py build/desk-clock.apk \
  https://github.com/AkatukiSora/android-desk-clock/releases/download/v1.8.2/desk-clock-12.apk
```

生成された `build/desk-clock-provisioning.png` と `build/desk-clock-provisioning.json` をAPKと同じリリースに添付します。QRにはAPKファイルそのもののSHA-256が入るため、別のビルドや配布URLに変更するときは作り直してください。

このホストでは既存の ADB サーバーが USB 端末を検出しなかったため、`ADB_LIBUSB=1 adb -P 15037 start-server` で検証し、その後の `adb` にも `-P 15037` を付けました。

現ROMで時計専用にする場合は、パッケージを削除せずユーザー0で無効にできます。戻すときは `disable-user` を `default-state` に置き換えます。

```sh
adb shell pm disable-user --user 0 com.android.vending
adb shell pm disable-user --user 0 com.google.android.gms
adb shell pm disable-user --user 0 com.google.android.apps.turbo
adb shell am force-stop com.google.android.apps.nexuslauncher
```

## Android 9で確認したこと

- 45秒テストで画面が `OFF` になり、予約アラーム後に時計のウィンドウへ `ON` で復帰しました。既存のホームタスクに `setTurnScreenOn()` を指定するだけでは、アラームは配送されてもこの端末では点灯しませんでした。
- 充電しながら、時刻指定でも 15:37 の消灯から 15:40 の自動点灯まで通しで確認しました。検証後は時刻を 23:00／07:00 に戻し、自動消灯はオフにしています。一晩の連続運転は未検証です。
- アプリの再起動ボタンを押してから約52秒で、端末に触れずに時計表示へ戻りました。Device Owner と、PlayストアおよびPlay開発者サービスの無効化は再起動後も保持されました。
- PlayストアとPlay開発者サービスを止めると従来の時計アプリはライセンス確認画面に進みました。この時計は両方を停止した状態で動作します。
- 旧ランチャーのタスクが残ったまま時計プロセスを強制終了すると、旧ランチャーが前面に出ました。旧ランチャーを一度終了してからやり直すと、時計が約1秒で新しいプロセスとして復帰しました。旧ランチャー自体はアンインストールしていません。
- Play開発者サービスを有効にするよう繰り返し通知していた Device Health Services（`com.google.android.apps.turbo`）も、時計専用機の構成では無効にしています。
- 現在のGPTは、`p30` が `userdata` で、純正のToshiba向け構成と比べて `system` と `cache` の境界が変わっています。`p30=vendor`、`p31=userdata` を要求する公式 `flox` 用レイアウトとは異なります。今回の構成は現ROMのままで動作しています。

### Google系サービスの短時間比較

同じ時計画面を表示し、PlayストアとPlay開発者サービスを **無効 → 有効 → 無効** に切り替えました。使用RAMは各区間4回の中央値、CPUとeMMC書き込みは各区間のシステム全体の値です。

| 状態 | CPU稼働率（I/O待ちを除く） | 使用RAM | eMMC書き込み |
| --- | ---: | ---: | ---: |
| 無効（1回目） | 28.5% | 683 MiB | 2.0 MiB |
| 有効（再有効化直後） | 49.2% | 874 MiB | 116.6 MiB |
| 無効（2回目） | 36.3% | 612 MiB | 0.9 MiB |

各区間は約30秒の観測です。再有効化直後の挙動を含むため、長期の平均負荷や電池寿命の比較には使えません。
