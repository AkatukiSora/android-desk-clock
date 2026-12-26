# Nexus 7 置き時計

Android 9 の Nexus 7（2013、Wi-Fi、`flo`）用の時計ホームです。時刻は分単位で更新し、ネットワーク権限、外部ライブラリ、常駐サービスを使いません。

別の端末へ応用する手順は [Android置き時計スキル](.agents/skills/android-desk-clock/SKILL.md) にまとめています。

## 端末での操作

- 時計を長押しすると、明るさ、消灯・点灯時刻、再起動、画面固定を設定できます。
- 「時計をホームに設定」を押すと既定のホームになり、再起動後も時計が開きます。この操作で Android の「充電中はスリープしない」を無効にし、画面ロックが設定されていなければロック画面も無効にします。時計が表示されている間は独自に画面を点灯し続けます。
- 「時刻指定で消灯・点灯」の初期値はオフです。時刻の初期値は 23:00 と 07:00。オンにすると次の設定時刻で動作します。「45秒の消灯テスト」で短時間の確認ができます。
- 画面固定中も長押しで設定を開き、「画面固定を解除」で通常の操作に戻れます。

## APK のビルドと設定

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

このホストでは既存の ADB サーバーが USB 端末を検出しなかったため、`ADB_LIBUSB=1 adb -P 15037 start-server` で検証し、その後の `adb` にも `-P 15037` を付けました。

現ROMで時計専用にする場合は、パッケージを削除せずユーザー0で無効にできます。戻すときは `disable-user` を `default-state` に置き換えます。

```sh
adb shell pm disable-user --user 0 com.android.vending
adb shell pm disable-user --user 0 com.google.android.gms
adb shell pm disable-user --user 0 com.google.android.apps.turbo
adb shell am force-stop com.google.android.apps.nexuslauncher
```

## 端末で確認したこと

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
