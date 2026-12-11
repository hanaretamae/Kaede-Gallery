#!/usr/bin/env bash
# Generates a fictional Vault for trying every gallery feature by hand.
# Use inside `nix develop` (needs ffmpeg). Output defaults to target/test-vault.
#   tools/make-test-vault.sh [--out DIR] [--bulk N] [--push]
# --push copies the Vault to /sdcard/Documents/KaedeTestVault on the single
# connected Android device, replacing only that folder.
set -euo pipefail

fail() {
  echo "error: $*" >&2
  exit 1
}

repo_root=$(git rev-parse --show-toplevel)
out=$repo_root/target/test-vault
bulk=300
push=false
device_dir=/sdcard/Documents/KaedeTestVault
while (($#)); do
  case $1 in
    --out) out=$2; shift 2 ;;
    --bulk) bulk=$2; shift 2 ;;
    --push) push=true; shift ;;
    *) fail "unknown argument: $1" ;;
  esac
done
[[ $bulk =~ ^[0-9]+$ ]] || fail "--bulk needs a number"
command -v ffmpeg >/dev/null || fail "ffmpeg was not found; run inside 'nix develop'"

# Only ever replace a directory this script created.
if [[ -e $out ]]; then
  [[ -f $out/.kaede-test-vault ]] || fail "$out exists and was not made by this script"
  rm -rf "$out"
fi
mkdir -p "$out"
touch "$out/.kaede-test-vault"
cd "$out"

ff() { ffmpeg -nostdin -hide_banner -loglevel error -y "$@"; }
note() { mkdir -p "$(dirname "$1")"; cat >"$1"; }

echo "Generating media..."
mkdir -p media/bulk media/動画 .obsidian
echo '{}' >.obsidian/app.json

# Still images in every supported format, size, and aspect ratio.
ff -f lavfi -i testsrc2=s=1024x1024 -frames:v 1 media/square.png
ff -f lavfi -i mandelbrot=s=1080x1920 -frames:v 1 media/portrait.jpg
ff -f lavfi -i smptehdbars=s=1920x800 -frames:v 1 -c:v libwebp media/landscape.webp
ff -f lavfi -i gradients=s=600x4000:seed=7 -frames:v 1 media/tall-panorama.png
ff -f lavfi -i gradients=s=4000x500:seed=8 -frames:v 1 media/wide-panorama.png
ff -f lavfi -i testsrc2=s=6000x4000 -frames:v 1 -q:v 3 media/huge-6000x4000.jpg
ff -f lavfi -i rgbtestsrc=s=16x16 -frames:v 1 media/tiny-16.png
ff -f lavfi -i cellauto=s=800x600:rule=110 -frames:v 1 -c:v libaom-av1 -still-picture 1 media/still.avif
ff -f lavfi -i life=s=320x320:mold=10:r=10 -t 3 media/animated.gif
ff -f lavfi -i testsrc=s=480x480:r=15 -t 3 -c:v libwebp_anim -loop 0 media/animated.webp
ff -f lavfi -i gradients=s=900x900:seed=3 -frames:v 1 "media/日本語 ファイル名 #1.png"
ff -f lavfi -i gradients=s=700x900:seed=4 -frames:v 1 "media/space name.png"
head -c 4096 /dev/urandom >media/corrupt.png

# Videos in every supported container.
ff -f lavfi -i testsrc2=s=1280x720:r=30 -f lavfi -i sine=frequency=440 -t 8 \
  -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest media/動画/clip-with-audio.mp4
ff -f lavfi -i mandelbrot=s=720x1280:r=30 -t 6 -c:v libx264 -pix_fmt yuv420p \
  media/動画/portrait-no-audio.mp4
ff -f lavfi -i testsrc=s=640x360:r=30 -f lavfi -i sine=frequency=660 -t 6 \
  -c:v libvpx-vp9 -pix_fmt yuv420p -b:v 500k -c:a libopus -shortest media/動画/clip.webm
ff -f lavfi -i smptebars=s=640x480:r=25 -t 5 -c:v libx264 -pix_fmt yuv420p media/動画/clip.mov
ff -f lavfi -i rgbtestsrc=s=640x360:r=25 -f lavfi -i sine=frequency=330 -t 5 \
  -c:v libx264 -pix_fmt yuv420p -c:a aac -shortest media/動画/clip.mkv
ff -f lavfi -i testsrc2=s=854x480:r=30 -f lavfi -i sine=frequency=220 -t 90 \
  -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest media/動画/long-90s.mp4

# Distinct images for the bulk notes.
for i in $(seq 0 29); do
  h=$((600 + (i * 97) % 700))
  ff -f lavfi -i "gradients=s=800x${h}:seed=$((i + 100)):n=$((2 + i % 6))" -frames:v 1 \
    "media/bulk/bulk-$(printf %02d "$i").png"
done

echo "Writing feature notes..."

note "features/01 すべての要素を含むノート.md" <<'EOF'
---
title: すべての要素を含む架空ノート
author:
  - 架空の作者
url: https://example.invalid/posts/1
tags:
  - source/art
  - source/service/pixiv
  - source/count/solo
  - source/format/painting
  - source/gender/female
  - source/meta/highres
  - source/rating/safe
  - source/type/human
  - copyright/fictional-world-a/character-one
  - 架空/タグ
published: 2026-03-01T12:00:00
created: 2026-03-02T08:30:00
updated: 2026-03-05
cover: ../media/square.png
---
# 見出し

[架空の作者](https://example.invalid/author)

![](<../media/square.png>)
![](<../media/portrait.jpg>)

これは架空の投稿文です。一行目。
二行目には **強調記法** や `コード` がありますが、Markdown は描画されずにそのまま表示されます。

> 架空の引用文。
>
> 空の引用行を挟んだ二段落目。

# 文書
## 関連
- [[Reference A]]
- [[Reference A|別名で表示するリンク]]
- [相対リンク](../links/Reference%20B.md)
- ![[Titled Target]]
- [[Does not exist]]
- https://example.invalid/plain-url
  - 入れ子のリスト項目
1. 番号付きリスト

## 覚書
- 架空のメモ
  - 二段目のインデント
    - 三段目のインデント
      - 四段目のインデント
  - 二段目の兄弟項目
- 二つ目のメモ（子なし）
- 三つ目のメモ
    - 一段飛ばしたインデント
普通の段落もメモとして残ります。
> メモ内の引用

```
コードブロックの中身も残ります
```
EOF

note "features/02 English headings.md" <<'EOF'
---
title: Fictional note with English headings
author: Fictional Author
url: https://example.invalid/posts/2
tags: [source/art, source/service/example, source/count/duo, source/gender/male, source/type/robot]
created: 2026-02-10
cover: ../media/landscape.webp
---
# Heading

Fictional post text in English.

# Document
## Related
- [[Reference C]]

## Memo
- Fictional memo.

### Notes
Notes is another default memo alias.
EOF

note "features/fictional_user-on-X-架空の投稿の抜粋.md" <<'EOF'
---
url: https://x.com/fictional_user/status/1234567890
tags:
  - source/art
  - source/service/x
  - source/count/group
  - source/rating/questionable
created: 2026-04-01
cover: ../media/portrait.jpg
---
# 架空の投稿の抜粋
[@fictional_user](https://x.com/fictional_user)

![](../media/portrait.jpg)

X の投稿を模した架空のノートです。ファイル名の抜粋がタイトルになり、作者のプロフィールリンクが出ます。

# 文書
EOF

note "features/03 複数メディア（重複あり）.md" <<'EOF'
---
title: 複数メディアと重複
tags: [source/art, source/meta/wip, source/format/sketch]
created: 2026-03-10
cover: ../media/square.png
---
# 複数メディア
![](<../media/square.png>)
![[../media/landscape.webp]]
![](../media/tall-panorama.png)
![](../media/wide-panorama.png)
![](../media/still.avif)
![](../media/animated.gif)
![](../media/animated.webp)
![](<../media/動画/clip-with-audio.mp4>)
![](../media/landscape.webp)

cover と本文の重複は一つにまとめられます。

# 文書
EOF

note "features/04 動画すべての形式.md" <<'EOF'
---
title: 動画（mp4・webm・mov・mkv・長尺）
tags: [source/art, source/meta/animated, source/service/misskey]
created: 2026-03-11
cover: ../media/動画/clip-with-audio.mp4
---
# 動画
![](<../media/動画/clip-with-audio.mp4>)
![](<../media/動画/portrait-no-audio.mp4>)
![](<../media/動画/clip.webm>)
![](<../media/動画/clip.mov>)
![](<../media/動画/clip.mkv>)
![](<../media/動画/long-90s.mp4>)

# 文書
EOF

note "features/05 巨大画像と極小画像.md" <<'EOF'
---
title: 巨大画像（6000×4000）と 16px 画像
tags: [source/art, source/meta/highres]
created: 2026-03-12
cover: ../media/huge-6000x4000.jpg
---
# 拡大縮小
![](../media/huge-6000x4000.jpg)
![](../media/tiny-16.png)

ピンチで拡大し、細部が粗くならないか確認します。

# 文書
EOF

note "features/06 ファイル名の特殊文字.md" <<'EOF'
---
title: パスの URL エンコードと日本語・空白
tags: [source/art, 架空/タグ]
created: 2026-03-13
cover: "../media/日本語 ファイル名 #1.png"
---
# 特殊文字
![](<../media/日本語 ファイル名 #1.png>)
![](../media/space%20name.png)
![](../media/%E6%97%A5%E6%9C%AC%E8%AA%9E%20%E3%83%95%E3%82%A1%E3%82%A4%E3%83%AB%E5%90%8D%20%231.png)

# 文書
EOF

note "features/07 見つからない・壊れたメディア.md" <<'EOF'
---
title: 存在しない・壊れた・Vault 外のメディア
tags: [source/art, source/meta/wip]
created: 2026-03-14
cover: ../media/missing-image.png
---
# 欠損
![](../media/missing-image.png)
![](../media/missing-video.mp4)
![](../media/corrupt.png)
![](../../outside-the-vault.png)
![](../media/square.png)

存在しないメディアは索引に残り、Vault の外を指すパスは拒否されます。

# 文書
EOF

note "features/08 投稿文が引用記号だけ.md" <<'EOF'
---
title: 投稿文が「>」だけ
tags: [source/art]
created: 2026-03-15
cover: ../media/space name.png
---
# 引用記号のみ
![](../media/space%20name.png)

>
>

# 文書
EOF

note "features/09 メディアなし.md" <<'EOF'
---
title: メディアのないノート
tags: [source/art, source/service/mastodon]
created: 2026-03-16
---
# メディアなし
本文だけの対象ノートです。

# 文書
## 覚書
- メディアがなくてもギャラリーに出るか確認
EOF

note "features/10 日付が解釈できない.md" <<'EOF'
---
title: 日付が自由な文字列
tags: [source/art, misc/unsorted]
published: 去年の夏ごろ
created: not a date
cover: ../media/still.avif
---
# 日付
![](../media/still.avif)

# 文書
EOF

note "features/11 非表示プレフィックスとその他カテゴリ.md" <<'EOF'
---
title: moc・add・pin と未分類タグ
tags:
  - source/art
  - moc/index
  - add/todo
  - pin/favorite
  - misc/unsorted
  - misc/another
  - copyright/fictional-world-a/character-two
  - copyright/fictional-world-b/series/subseries/deep-character
  - copyright/original
created: 2026-03-17
cover: ../media/animated.gif
---
# タグ
![](../media/animated.gif)

# 文書
EOF

note "features/12 作者キーの別名.md" <<'EOF'
---
title: 作者キーを複数持つノート
author:
  - 一人目の架空作者
  - 二人目の架空作者
artist: 設定で作者キーに artist を追加すると表示される作者
tags: [source/art, source/count/duo]
created: 2026-03-18
cover: ../media/animated.webp
---
# 作者
![](../media/animated.webp)

# 文書
EOF

note "features/sub/13 ノートからの相対リンク.md" <<'EOF'
---
title: リンク解決方式の比較
tags: [source/art]
created: 2026-03-19
cover: ../../media/tiny-16.png
---
# リンク
![](../../media/tiny-16.png)

設定の「Markdown Link / WikiLink」を切り替えて、同じリンクの行き先が変わるか確認します。

# 文書
## 関連
- [[Reference A]]
- [[links/nested/Reference A]]
- [ノート相対](../../links/nested/Reference%20A.md)
- [Vault ルート相対](links/Reference%20A.md)
- [[壊れた YAML]]
- [[01 すべての要素を含むノート]]
EOF

# BOM and CRLF line endings.
printf '\xef\xbb\xbf---\r\ntitle: BOM と CRLF\r\ntags: [source/art]\r\ncreated: 2026-03-20\r\ncover: ../media/landscape.webp\r\n---\r\n# BOM\r\n![](../media/landscape.webp)\r\n\r\nCRLF \xe3\x81\xae\xe6\x9c\xac\xe6\x96\x87\r\n\r\n# \xe6\x96\x87\xe6\x9b\xb8\r\n' \
  >"features/14 BOM と CRLF.md"

echo "Writing link targets and warning cases..."

for dir in links links/nested; do
  note "$dir/Reference A.md" <<EOF
---
title: Reference A ($dir)
tags: [reference/target]
---
# Reference A
ギャラリーに出ないリンク先ノート。場所: $dir

## セクション
EOF
done
note "Reference A.md" <<'EOF'
---
title: Reference A (Vault root)
tags: [reference/target]
---
# Reference A
Vault 直下の同名ノート。
EOF
note "links/Reference B.md" <<'EOF'
---
tags: [reference/target]
---
# Reference B
相対 Markdown リンクの行き先。
EOF
note "links/Reference C.md" <<'EOF'
---
tags: [reference/target]
---
# Reference C
English headings note links here.
EOF
note "links/differently-named-file.md" <<'EOF'
---
title: Titled Target
tags: [reference/target]
---
# Titled Target
ファイル名ではなくタイトルで解決されるリンク先。
EOF

mkdir -p warnings
note "warnings/壊れた YAML.md" <<'EOF'
---
tags: [this yaml is broken
---
読めないノートは警告数に入り、走査は止まりません。
EOF
note "warnings/YAML alias.md" <<'EOF'
---
base: &base source/art
tags: [*base]
---
YAML の alias は拒否されます。
EOF
{
  echo '---'
  echo 'tags:'
  echo '  - source/art'
  for i in $(seq 1 300); do echo "  - too-many/tag-$i"; done
  echo '---'
  echo 'タグが 256 個を超えるノート。'
} >"warnings/タグが多すぎる.md"
{
  printf -- '---\ntags: [source/art]\n---\n'
  # head closes the pipe early, so yes exits on SIGPIPE.
  yes '2 MiB を超えるノートは上限で警告になります。' 2>/dev/null | head -c $((2 * 1024 * 1024 + 4096)) || true
} >"warnings/2MiB を超える.md"
printf -- '---\ntags: [source/art]\n---\n\xff\xfe invalid UTF-8\n' >"warnings/不正な UTF-8.md"

# Ignored by the scanner: dot folders and sync-conflict copies.
for ignored in ".trash/削除済み.md" "warnings/同期の競合.sync-conflict-20260101-000000-ABCDEFG.md"; do
  note "$ignored" <<EOF
---
tags: [source/art]
---
# 無視されるはずのノート
これがギャラリーに出たら不具合です。
EOF
done

echo "Writing $bulk bulk notes..."

words=(aurora basalt cinder dahlia ember fjord glacier harbor iris juniper kestrel lantern
  meadow nebula opal pebble quartz river saffron thistle umber velvet willow xenon yarrow zephyr
  夕暮れ 海辺 森 星空 雨 雪景色 花 都市 灯台 草原)
services=(x pixiv misskey mastodon example)
counts=(solo duo group)
formats=(painting pixel 3d sketch)
genders=(female male unknown)
types=(human furry robot)
ratings=(safe questionable)
works=(fictional-world-a/character-one fictional-world-a/character-two fictional-world-b/series/subseries/deep-character original)
for i in $(seq 1 "$bulk"); do
  w1=${words[$((i % ${#words[@]}))]}
  w2=${words[$(((i * 7 + 3) % ${#words[@]}))]}
  month=$(printf %02d $((1 + i % 12)))
  day=$(printf %02d $((1 + (i * 5) % 28)))
  img=$(printf %02d $((i % 30)))
  img2=$(printf %02d $(((i * 11 + 5) % 30)))
  num=$(printf %04d "$i")
  file="bulk/2025-$month/bulk-$num $w1.md"
  {
    echo '---'
    echo "title: \"$num $w1 $w2\""
    echo "author: 架空の作者 $((i % 9))"
    echo "url: https://example.invalid/bulk/$i"
    echo 'tags:'
    echo '  - source/art'
    echo "  - source/service/${services[$((i % 5))]}"
    echo "  - source/count/${counts[$((i % 3))]}"
    echo "  - source/format/${formats[$((i % 4))]}"
    echo "  - source/gender/${genders[$(((i / 2) % 3))]}"
    echo "  - source/type/${types[$(((i / 3) % 3))]}"
    echo "  - source/rating/${ratings[$((i % 7 == 0))]}"
    echo "  - copyright/${works[$((i % 4))]}"
    ((i % 10 == 0)) && echo '  - pin/favorite'
    echo "created: 2025-$month-${day}T$(printf %02d $((i % 24))):00:00"
    echo "cover: ../../media/bulk/bulk-$img.png"
    echo '---'
    echo "# $w1"
    echo "![](../../media/bulk/bulk-$img.png)"
    ((i % 4 == 0)) && echo "![](../../media/bulk/bulk-$img2.png)"
    ((i % 15 == 0)) && echo '![](<../../media/動画/clip.webm>)'
    echo
    echo "架空の投稿文 $num。キーワード: $w1 $w2"
    echo
    echo '# 文書'
    if ((i % 3 == 0)); then
      echo '## 関連'
      echo '- [[Reference A]]'
    fi
    if ((i % 5 == 0)); then
      echo '## 覚書'
      echo "- メモ $num"
    fi
  } | note "$file"
done

notes=$(find . -name '*.md' | wc -l)
echo "Wrote $notes notes to $out"

if $push; then
  adb=${ANDROID_HOME:+$ANDROID_HOME/platform-tools/adb}
  [[ -x ${adb:-} ]] || adb=$(command -v adb) || fail "adb was not found"
  [[ $("$adb" devices | grep -c $'\tdevice$') == 1 ]] || fail "connect exactly one Android device"
  "$adb" shell rm -rf "$device_dir"
  "$adb" shell mkdir -p "$device_dir"
  "$adb" push --sync "$out/." "$device_dir" >/dev/null
  echo "Pushed to $device_dir; choose that folder in the app."
fi
