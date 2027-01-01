# v2のAPK署名

正式版・RC・PRプレビューは別々の ECDSA P-384 鍵で署名します。以下のフィンガープリントは、Androidが更新時に比較する**署名証明書のSHA-256**です。PEMの公開鍵文字列そのものをハッシュした値ではありません。

配布されたAPKは `apksigner verify --print-certs APKファイル` で検証し、`Signer #1 certificate SHA-256 digest` が対象の値と一致することを確認できます。大文字・小文字やコロンの有無は関係ありません。

## 正式版

- アプリID: `dev.sora_lab.deskclock`
- 証明書SHA-256: `e17e675d7e9b0f385f89439c2b96be088410fb32b8b65468f07aa5fe2df899c2`

```pem
-----BEGIN PUBLIC KEY-----
MHYwEAYHKoZIzj0CAQYFK4EEACIDYgAEZjRRy7rk0qDRQsGyuKcFAudT8aNARrRm
OVksObUz7MxQuwXxaRxh5hWhzV3NlrXafuBfBM23SoFleyTM7NSf8ohsOp5c0gBd
PZj7ZK6KHb0ms0rjGF5KhFfIPThBDTnN
-----END PUBLIC KEY-----
```

## RC

- アプリID: `dev.sora_lab.deskclock.rc`
- 証明書SHA-256: `e5960a315458c9e25b95dc20320629d68203d4735191bb93bd9edc27107bddf9`

```pem
-----BEGIN PUBLIC KEY-----
MHYwEAYHKoZIzj0CAQYFK4EEACIDYgAE0Sq4xOr2UfDK6N9AQdewwealZiLEM3rn
LG3lImGyUCaH7YEdJH4mpM3D9KPZx4MtJou/082zTB8+m5oyNeBAFoZo+HMgbjdh
QJjxfH5QHy7xBsA7EAmWoHs+94lPxCov
-----END PUBLIC KEY-----
```

## PRプレビュー

- アプリID: `dev.sora_lab.deskclock.pr<PR番号>`
- 証明書SHA-256: `e73bbd7de091f2d94542a5e4498bb4a248609b1a747b7804407eb45f5176c8bf`

```pem
-----BEGIN PUBLIC KEY-----
MHYwEAYHKoZIzj0CAQYFK4EEACIDYgAEYTckzhxzpCpTCcK1C/e46cehYN3PsAG1
OY3G4LC9p+O9EM3K9ssfmJa86HL7fCp1PxNGQuchNgcfzKWaCV7+CRrq1rA+pMA7
hQ7TmZ4QbNQT+f476QA/nEJQX1syut/z
-----END PUBLIC KEY-----
```
