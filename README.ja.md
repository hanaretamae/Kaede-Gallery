<p align="center">
  <img alt="Kaede Gallery のアイコン" src="kotlin/shared-assets/branding/kaede-gallery-icon.png" width="128" height="128">
</p>

<h1 align="center">Kaede Gallery</h1>

<p align="center">
  <a href="README.md">English</a> | 日本語
</p>

<p align="center">
  Kaede Gallery は、Obsidian の Vault（保管庫）内にあるタグ付きノートの画像や動画を、
  オフラインで閲覧できる読み取り専用のギャラリーです。<br>
  アプリには Kotlin Multiplatform と Compose を採用し、ノートの解析、インデックス作成、
  Kotlin との連携部分（FFI）を Rust で実装しています。
</p>

<p align="center">
  <img alt="対応プラットフォーム" src="https://img.shields.io/badge/platform-Android%20%7C%20Linux%20%7C%20Windows-informational">
  <img alt="Rust コア" src="https://img.shields.io/badge/core-Rust-orange">
  <img alt="Kotlin Multiplatform と Compose の UI" src="https://img.shields.io/badge/UI-Kotlin%20Multiplatform%20%2F%20Compose-7F52FF">
  <img alt="既定でオフライン" src="https://img.shields.io/badge/network-offline%20by%20default-success">
</p>

> [!IMPORTANT]
> Kaede Gallery は Vault に一切書き込みません。インデックス、サムネイル、設定は
> Vault の外にあるアプリ専用の非公開領域に保存します。
>
> アプリが自動でネットワークに接続したり、テレメトリーや利用状況の分析データを
> 送信したりすることはありません。外部 URL を開くのは、利用者が明示的に操作したときだけです。

## 主な機能

- ノート単位での表示と、すべての画像・動画を並べる表示を切り替えられます。ページ設定やレイアウトも変更できます。
- ノート名やパスをあいまい検索できます。タグ検索では `#tag`（OR）、`+#tag`（AND）、`-#tag`（除外）を組み合わせられます。
- 階層タグで絞り込み、作成日や公開日で並べ替えられます。
- 画像や動画を見ながら、ノートの詳細、メモ、関連リンクを確認できます。
- Markdown リンクや Obsidian のウィキリンクから、選択中の Vault 内の別のノートを開けます。
- 表示言語、外観、ノートの見出し名、フロントマターのキー、タグのルールを設定できます。

画面の表示言語は日本語と英語に対応しています。アプリ内の動画再生には、
Android では Media3、Linux では GStreamer、Windows では Media Foundation を使用します。
再生できない場合は「メディアを開く」を選ぶと、既定のアプリで動画を開けます。

## 使い方

1. Vault のフォルダーを選びます。アプリは読み取り権限のみを要求します。
2. Obsidian で、ギャラリーに表示したいノートにタグを付けます。既定のタグは `source/art` です。
3. 検索や絞り込みで目的のノートを探し、タイルを開いて画像や動画、ノートの詳細を確認します。

以下は架空のノートの例です。

```markdown
---
created: 2026-01-02
tags:
  - source/art
  - source/type/illustration
cover: media/sample.png
---

# 夏の風景

![](media/sample.png)

ここに投稿本文を書きます。

# 文書

## 関連

- [別のノート](other-note.md)
- [[another-note]]

## 覚書

- ビューアーの詳細欄に表示するメモ
```

ノートの先頭に YAML フロントマターを置き、`tags` リストにタグを 1 つ以上指定してください。
画像や動画は `![](…)` または `![[…]]` で埋め込めます。
「関連」や「覚書」などの見出し名は設定で変更でき、`Related` や `Memo` も使えます。

ノートの文字コードは UTF-8（BOM の有無は問いません）、改行コードは LF または CRLF に対応しています。
ノートは最大 2 MiB、フロントマターは最大 256 KiB、タグは最大 256 個、YAML の入れ子は最大 64 階層です。
YAML エイリアスの展開による攻撃を防ぐため、エイリアスを含む入力はデシリアライズ前に拒否します。

## プライバシーと安全性

- Vault には常に読み取り専用でアクセスし、ファイルを開く前にパスを検証します。
- インデックスとキャッシュは再作成できます。保存先は Vault の外にあるアプリ専用の非公開領域です。
- コアとパーサーはオフラインで動作し、入力サイズに上限を設けています。ログやエラーメッセージにノートの内容は含めません。
- Rust コアでは `unsafe` コードを禁止しています。ネットワーク通信用のライブラリにも依存しません。
- 環境によって SQLite のビルド設定が異なるため、`rusqlite` を通じて同梱の SQLite を使用します。

## ダウンロードとソースからのビルド

公開版は [GitHub Releases](https://github.com/hanaretamae/Kaede-Gallery/releases)
からダウンロードできます。ビルドと検証の手順は [CONTRIBUTING.md](CONTRIBUTING.md)、
リリースの手順は[リリースガイド](docs/releasing.md)をご覧ください。

Nix Flakes を使う場合、`latest` ブランチは常に最新の安定版を指します。
公開済みのバージョンを使うには、次のように参照先の末尾に `/latest` を指定します。

```sh
nix run github:hanaretamae/Kaede-Gallery/latest
```

同じ参照先を flake の入力として `inputs.kaede-gallery.url = "github:hanaretamae/Kaede-Gallery/latest";`
と指定すると、`packages`、`nixosModules`、`homeManagerModules` の各出力を利用できます。
新しいリリースに更新するには `nix flake update kaede-gallery` を実行します。

バージョンを固定した開発環境で、架空のデータを使って Rust CLI を試せます。

```sh
nix develop
cargo run --release -p gallery-cli --bin generate-dummy-vault -- /tmp/kaede-gallery-demo --notes 100
cargo run --release -p gallery-cli -- scan /tmp/kaede-gallery-demo
```

リポジトリの `testdata/dummy-vault` にも架空のノートとメディアが入っています。
個人の Vault はテストに使わないでください。

## プロジェクト情報

- [設計と実装方針](docs/design.md) — 要件、仕様、アーキテクチャ、プライバシー、セキュリティ、各開発フェーズの範囲
- [ドキュメント一覧](docs/README.md) — 各文書の役割と保存場所
- [開発環境と検証手順](CONTRIBUTING.md) — 開発環境の構築とビルド、テスト、Lint のコマンド
- [AI エージェント向け共通指示](AGENTS.md) — このリポジトリで AI コーディングエージェントが常に従う規則
- [AI 開発方針](docs/AI_DEVELOPMENT.md) — エージェントが作業に関連する箇所だけを参照する詳細方針
- [サードパーティに関する表記](THIRD_PARTY_NOTICES.md) — 外部ライブラリとメディアツールのライセンス
- [MIT ライセンス](LICENSE) — このプロジェクトのライセンス
