#!/bin/bash
set -eu

GOPATH=${GOPATH:-$(go env GOPATH)}
bin="$GOPATH/bin"
mkdir -p "$bin" "$GOPATH/pkg/gomobile"
# The fork's init command installs upstream gobind@latest, which requires
# a newer Go toolchain. Build both tools at the same pinned revision.
revision=17d6af34f6bd6d7e1e428e0c652c8b54a46bda4f
if [ ! -x "$bin/gomobile-matsuri" ] || [ ! -x "$bin/gobind-matsuri" ] ||
   [ "$(cat "$bin/.nemubox-mobile-rev" 2>/dev/null || true)" != "$revision" ]; then
    mkdir -p .build
    src=$(mktemp -d "$PWD/.build/gomobile-XXXXXXXX")
    git clone --no-checkout https://github.com/MatsuriDayo/gomobile.git "$src"
    (
        cd "$src"
        git checkout --detach "$revision"
        # These two go.mod files differ only on the minimum Go directive.
        git show 395d808d53cdcc50f14b84fcb8049ba2c6427a69:go.mod > go.mod
        go build -o "$bin/gomobile-matsuri" ./cmd/gomobile
        go build -o "$bin/gobind-matsuri" ./cmd/gobind
    )
    printf '%s' "$revision" > "$bin/.nemubox-mobile-rev"
fi
