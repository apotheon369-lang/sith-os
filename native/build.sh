#!/bin/bash
# Builds sithpty for every chip Sith OS runs on. Needs clang and lld only.
cd "$(dirname "$0")" && for t in arm64-v8a:aarch64-linux-gnu: armeabi-v7a:armv7a-linux-gnueabi:-marm x86_64:x86_64-linux-gnu:-mno-red-zone; do IFS=: read abi tr x <<<"$t"; mkdir -p ../app/jni/$abi
clang --target=$tr $x -O2 -static -nostdlib -ffreestanding -fno-builtin -fno-stack-protector -fomit-frame-pointer -fno-unwind-tables -fno-asynchronous-unwind-tables -Wall -fuse-ld=lld -Wl,-z,max-page-size=16384,-z,separate-code,--build-id=none -s -o ../app/jni/$abi/libsithpty.so sithpty.c || exit 1; done
