#!/bin/sh
# Installs Tscript (Linux, macOS):
#
#     curl -fsSL <url of this script> | sh
#     curl -fsSL <url of this script> | sh -s -- --no-modify-path
#
# It downloads the release archive of this platform (with a Java runtime, nothing else is
# needed), installs it into ~/.tscript and makes 'tscript' a command: a link in ~/.local/bin if
# that is on the PATH, else ~/.tscript/bin is added to the PATH in the shell's startup file.
# Installing again updates Tscript; installed packages (~/.tscript/packages) and the storage of
# save/load are kept.
#
# Options (or environment variables):
#     --version <tag>      a release, e.g. v1.2.0 (TSCRIPT_VERSION; default: the latest)
#     --home <directory>   where to install (TSCRIPT_HOME; default: ~/.tscript)
#     --archive <file>     install a downloaded archive instead of downloading one
#     --no-modify-path     do not change the PATH or the shell's startup files
#     --uninstall          remove Tscript (installed packages and the storage are kept)
# TSCRIPT_DOWNLOAD_URL: where the releases are (default: the GitHub releases of Tscript).
set -eu

DOWNLOAD_URL="${TSCRIPT_DOWNLOAD_URL:-https://github.com/Leko1705/Tscript/releases}"
VERSION="${TSCRIPT_VERSION:-latest}"
HOME_DIRECTORY="${TSCRIPT_HOME:-$HOME/.tscript}"
ARCHIVE=""
MODIFY_PATH=1
UNINSTALL=0

BLOCK_START="# >>> tscript >>>"
BLOCK_END="# <<< tscript <<<"

say() { printf '%s\n' "$*"; }
fail() { printf 'tscript install: %s\n' "$*" >&2; exit 1; }

usage() {
    cat <<'USAGE'
Installs Tscript into ~/.tscript and makes 'tscript' a command.

    curl -fsSL <url of install.sh> | sh -s -- [options]

Options:
    --version <tag>      a release, e.g. v1.2.0 (default: the latest)
    --home <directory>   where to install (default: TSCRIPT_HOME or ~/.tscript)
    --archive <file>     install a downloaded archive instead of downloading one
    --no-modify-path     do not change the PATH or the shell's startup files
    --uninstall          remove Tscript (installed packages and the storage are kept)
USAGE
}

while [ $# -gt 0 ]; do
    case "$1" in
        --version) [ $# -ge 2 ] || fail "--version needs a value"; VERSION="$2"; shift 2 ;;
        --home) [ $# -ge 2 ] || fail "--home needs a value"; HOME_DIRECTORY="$2"; shift 2 ;;
        --archive) [ $# -ge 2 ] || fail "--archive needs a value"; ARCHIVE="$2"; shift 2 ;;
        --no-modify-path) MODIFY_PATH=0; shift ;;
        --uninstall) UNINSTALL=1; shift ;;
        -h|--help) usage; exit 0 ;;
        *) fail "unknown option: $1 (see --help)" ;;
    esac
done

# an absolute path without a trailing '/'
case "$HOME_DIRECTORY" in
    /*) ;;
    *) HOME_DIRECTORY="$(pwd)/$HOME_DIRECTORY" ;;
esac
HOME_DIRECTORY="${HOME_DIRECTORY%/}"
BIN="$HOME_DIRECTORY/bin"

# The installation replaces bin/, runtime/ and lib/ of the directory: never do that in the home
# directory itself, the root, or a directory that is used for something else.
check_home_directory() {
    case "$HOME_DIRECTORY" in
        ""|/|"${HOME%/}") fail "refusing to install into $HOME_DIRECTORY: choose a directory of its own, e.g. $HOME/.tscript" ;;
    esac
    if [ -d "$HOME_DIRECTORY/bin" ] && [ ! -f "$HOME_DIRECTORY/runtime/tscript.jar" ]; then
        fail "$HOME_DIRECTORY has a bin/ directory but is no Tscript installation: choose another directory with --home"
    fi
}

# ------------------------------------------------------------------ PATH

on_path() {
    case ":$PATH:" in
        *":$1:"*) return 0 ;;
    esac
    return 1
}

# The startup files of the user's shell that get the PATH entry.
startup_files() {
    case "$(basename "${SHELL:-sh}")" in
        zsh) printf '%s\n' "${ZDOTDIR:-$HOME}/.zshrc" ;;
        bash)
            printf '%s\n' "$HOME/.bashrc"
            # login shells (the default of macOS' Terminal) do not read .bashrc
            if [ "$(uname -s)" = Darwin ]; then printf '%s\n' "$HOME/.bash_profile"; fi
            ;;
        fish) printf '%s\n' "$HOME/.config/fish/config.fish" ;;
        *) printf '%s\n' "$HOME/.profile" ;;
    esac
}

# Removes the block of an earlier installation from a startup file.
remove_block() {
    [ -f "$1" ] || return 0
    grep -q "^$BLOCK_START\$" "$1" || return 0
    awk -v start="$BLOCK_START" -v end="$BLOCK_END" '
        $0 == start { skip = 1; next }
        $0 == end { skip = 0; next }
        !skip { print }
    ' "$1" > "$1.tscript-tmp" && cat "$1.tscript-tmp" > "$1" && rm -f "$1.tscript-tmp"
}

add_block() {
    remove_block "$1"
    mkdir -p "$(dirname "$1")"
    case "$1" in
        *.fish) line="set -gx PATH \"$BIN\" \$PATH" ;;
        *) line="export PATH=\"$BIN:\$PATH\"" ;;
    esac
    # on a line of its own, without piling up empty lines on every installation
    if [ -s "$1" ] && [ -n "$(tail -c 1 "$1")" ]; then printf '\n' >> "$1"; fi
    printf '%s\n%s\n%s\n' "$BLOCK_START" "$line" "$BLOCK_END" >> "$1"
}

# Makes 'tscript' a command; prints what the user has to do.
link_command() {
    if on_path "$BIN"; then
        say "'tscript' is ready: $BIN is on your PATH."
        return
    fi
    LOCAL_BIN="$HOME/.local/bin"
    if [ "$MODIFY_PATH" = 1 ] && on_path "$LOCAL_BIN"; then
        mkdir -p "$LOCAL_BIN"
        if [ -e "$LOCAL_BIN/tscript" ] && [ ! -L "$LOCAL_BIN/tscript" ]; then
            fail "$LOCAL_BIN/tscript exists and is no link: remove it or install with --no-modify-path"
        fi
        ln -sf "$BIN/tscript" "$LOCAL_BIN/tscript"
        say "'tscript' is ready: linked $LOCAL_BIN/tscript -> $BIN/tscript"
        return
    fi
    if [ "$MODIFY_PATH" = 1 ]; then
        for file in $(startup_files); do
            add_block "$file"
            say "added $BIN to the PATH in $file"
        done
        say "Open a new terminal (or run: export PATH=\"$BIN:\$PATH\") to use 'tscript'."
    else
        say "Add $BIN to your PATH to use 'tscript', e.g.: export PATH=\"$BIN:\$PATH\""
    fi
}

# ------------------------------------------------------------------ uninstall

if [ "$UNINSTALL" = 1 ]; then
    check_home_directory
    [ -f "$HOME_DIRECTORY/runtime/tscript.jar" ] || fail "no Tscript installation in $HOME_DIRECTORY"
    if [ -L "$HOME/.local/bin/tscript" ]; then
        case "$(ls -ld "$HOME/.local/bin/tscript")" in
            *"-> $BIN/tscript") rm -f "$HOME/.local/bin/tscript"; say "removed the link $HOME/.local/bin/tscript" ;;
        esac
    fi
    for file in "${ZDOTDIR:-$HOME}/.zshrc" "$HOME/.bashrc" "$HOME/.bash_profile" "$HOME/.profile" "$HOME/.config/fish/config.fish"; do
        if [ -f "$file" ] && grep -q "^$BLOCK_START\$" "$file"; then
            remove_block "$file"
            say "removed the PATH entry from $file"
        fi
    done
    rm -rf "${HOME_DIRECTORY:?}/bin" "${HOME_DIRECTORY:?}/runtime" "${HOME_DIRECTORY:?}/lib" "${HOME_DIRECTORY:?}/VERSION"
    say "removed Tscript from $HOME_DIRECTORY"
    if [ -n "$(ls -A "$HOME_DIRECTORY" 2>/dev/null)" ]; then
        say "kept: $(ls -A "$HOME_DIRECTORY" | tr '\n' ' ')(remove $HOME_DIRECTORY to delete them too)"
    else
        rmdir "$HOME_DIRECTORY"
    fi
    exit 0
fi

# ------------------------------------------------------------------ download

check_home_directory

TEMPORARY=$(mktemp -d 2>/dev/null || mktemp -d -t tscript)
trap 'rm -rf "$TEMPORARY"' EXIT INT TERM

if [ -z "$ARCHIVE" ]; then
    case "$(uname -s)" in
        Linux) OS=linux ;;
        Darwin) OS=macos ;;
        *) fail "unsupported system: $(uname -s) (on Windows use install.ps1)" ;;
    esac
    case "$(uname -m)" in
        x86_64|amd64) ARCH=x64 ;;
        aarch64|arm64) ARCH=aarch64 ;;
        *) fail "unsupported processor: $(uname -m)" ;;
    esac
    # a shell running under Rosetta reports x86_64 on Apple silicon
    if [ "$OS" = macos ] && [ "$ARCH" = x64 ] && [ "$(sysctl -n hw.optional.arm64 2>/dev/null || echo 0)" = 1 ]; then
        ARCH=aarch64
    fi

    ASSET="tscript-$OS-$ARCH.tar.gz"
    if [ "$VERSION" = latest ]; then
        URL="$DOWNLOAD_URL/latest/download/$ASSET"
    else
        URL="$DOWNLOAD_URL/download/$VERSION/$ASSET"
    fi

    download() {
        if command -v curl >/dev/null 2>&1; then
            curl -fsSL --retry 3 "$1" -o "$2"
        elif command -v wget >/dev/null 2>&1; then
            wget -q "$1" -O "$2"
        else
            fail "curl or wget is needed to download Tscript"
        fi
    }

    say "downloading $URL"
    ARCHIVE="$TEMPORARY/$ASSET"
    download "$URL" "$ARCHIVE" || fail "can not download $URL"
    download "$URL.sha256" "$ARCHIVE.sha256" || fail "can not download the checksum $URL.sha256"

    EXPECTED=$(cut -d ' ' -f 1 < "$ARCHIVE.sha256")
    if command -v sha256sum >/dev/null 2>&1; then
        ACTUAL=$(sha256sum "$ARCHIVE" | cut -d ' ' -f 1)
    elif command -v shasum >/dev/null 2>&1; then
        ACTUAL=$(shasum -a 256 "$ARCHIVE" | cut -d ' ' -f 1)
    else
        fail "sha256sum or shasum is needed to check the download"
    fi
    [ "$EXPECTED" = "$ACTUAL" ] || fail "the download is damaged (checksum mismatch), please try again"
fi

[ -f "$ARCHIVE" ] || fail "no such archive: $ARCHIVE"

# ------------------------------------------------------------------ install

mkdir -p "$TEMPORARY/extracted"
tar -xzf "$ARCHIVE" -C "$TEMPORARY/extracted" || fail "can not extract $ARCHIVE"
NEW="$TEMPORARY/extracted/tscript"
[ -f "$NEW/runtime/tscript.jar" ] && [ -f "$NEW/bin/tscript" ] || fail "$ARCHIVE is no Tscript archive"

mkdir -p "$HOME_DIRECTORY"
for part in bin runtime lib; do
    rm -rf "${HOME_DIRECTORY:?}/$part"
    mv "$NEW/$part" "$HOME_DIRECTORY/$part"
done
cp "$NEW/VERSION" "$HOME_DIRECTORY/VERSION"
mkdir -p "$HOME_DIRECTORY/packages"
chmod +x "$BIN/tscript"

INSTALLED=$("$BIN/tscript" --version 2>/dev/null) || fail "the installed runtime does not start: $BIN/tscript --version"
say "installed $INSTALLED into $HOME_DIRECTORY"
link_command
