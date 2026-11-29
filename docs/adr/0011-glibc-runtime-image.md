# 0011 api の実行用イメージを glibc のものにする

2026-11-30 採用

## 状況

api の実行用イメージは `eclipse-temurin:25-jre-alpine` だった。0010 で、検証を `catdoc-verify` に任せ、この実行ファイルを api のイメージに入れることにした。

`catdoc-verify` は Lean のランタイムを静的にリンクし、C の標準ライブラリ(glibc)は動的にリンクする。Alpine の C の標準ライブラリは musl なので、その上では動かない。

## 決定

実行用イメージを `eclipse-temurin:25-jre` にする。土台は Ubuntu で、C の標準ライブラリは glibc。`catdoc-verify` は Dockerfile の別の段(`debian:bookworm`)でビルドし、`/app/bin/catdoc-verify` に写す。

## 理由

- glibc の上なら、`catdoc-verify` がそのまま動く
- `catdoc-verified` が Linux で確かめているのも、Debian bookworm でビルドして glibc の上で動かす形で、同じ組み合わせになる
- 同じ Temurin の Java 25 なので、Java の版と配布元は変わらない

## 結果

- 土台が Alpine より大きくなる
- Ubuntu の土台には `wget` も `curl` もないので、compose の healthcheck に使う `wget` をイメージで入れる
- `catdoc-verify` は bookworm の glibc 2.36 でビルドするので、実行用イメージの glibc がそれより古いと動かないことがある。2026-11-30 に作ったイメージは Ubuntu 26.04、glibc 2.43 だった

## 採らなかった案

- Alpine に glibc の互換層を入れる: 互換層の上で Lean のランタイムが正しく動くかを、別に確かめる必要がある。`catdoc-verified` が確かめている環境からも外れる
