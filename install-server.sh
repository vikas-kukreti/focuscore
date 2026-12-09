#!/usr/bin/env bash
set -euo pipefail

# FocusCore sync server one-line installer for Linux, WSL, and macOS.
# Downloads the matching fcs binary and focuscore-server-SHA256SUMS from the
# same GitHub release, verifies the SHA-256 checksum, installs to ~/.local/bin/fcs
# without sudo, and runs `fcs install --yes`.

TMP_DIR=""

cleanup() {
    if [[ -n "${TMP_DIR:-}" && -d "${TMP_DIR:-}" ]]; then
        rm -rf -- "$TMP_DIR"
    fi
}
trap cleanup EXIT

usage() {
    cat <<'EOF'
FocusCore Sync Server Installer (Linux / WSL / macOS)

Usage:
  install-server.sh [options]

Options:
  --no-autostart     Do not configure login autostart (systemd / LaunchAgent)
  --bind <addr>      Bind address to configure (default: 0.0.0.0:5123, or random free port if busy)
  --version <tag>    Install a specific release tag (e.g. v0.3.15)
  --help, -h         Show this help message

Examples:
  curl -fsSL https://github.com/vikas-kukreti/focuscore/releases/latest/download/install-server.sh | bash
  curl -fsSL https://github.com/vikas-kukreti/focuscore/releases/latest/download/install-server.sh | bash -s -- --no-autostart --bind 127.0.0.1:8080
EOF
}

fail() {
    echo "error: $*" >&2
    exit 1
}

detect_os() {
    local uname_s
    uname_s="$(uname -s)"
    case "$uname_s" in
        Linux)  echo "linux" ;;
        Darwin) echo "darwin" ;;
        *)      fail "unsupported operating system: $uname_s (expected Linux or Darwin)" ;;
    esac
}

detect_arch() {
    local uname_m
    uname_m="$(uname -m)"
    case "$uname_m" in
        x86_64|amd64)  echo "amd64" ;;
        aarch64|arm64) echo "arm64" ;;
        *)             fail "unsupported CPU architecture: $uname_m (expected amd64 or arm64)" ;;
    esac
}

is_wsl() {
    [[ -n "${WSL_DISTRO_NAME:-}" ]] || grep -qi microsoft /proc/version 2>/dev/null
}

sha256_file() {
    local file="$1"
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$file" | awk '{print tolower($1)}'
    elif command -v shasum >/dev/null 2>&1; then
        shasum -a 256 "$file" | awk '{print tolower($1)}'
    elif command -v openssl >/dev/null 2>&1; then
        openssl dgst -sha256 "$file" | awk '{print tolower($NF)}'
    else
        fail "no SHA-256 verification tool found (install sha256sum, shasum, or openssl)"
    fi
}

lookup_expected_sha256() {
    local sums_file="$1"
    local asset_name="$2"
    awk -v target="$asset_name" '
        /^[[:space:]]*#/ || /^[[:space:]]*$/ { next }
        {
            file = $2
            sub(/^\*/, "", file)
            sub(/^.*\//, "", file)
            if (file == target) {
                print tolower($1)
                exit
            }
        }
    ' "$sums_file"
}

resolve_download_base() {
    local releases_url="$1"
    local req_version="$2"

    if [[ -n "$req_version" ]]; then
        local tag="$req_version"
        if [[ "$tag" != v* ]]; then
            tag="v${tag}"
        fi
        echo "${releases_url%/}/download/${tag}"
        return 0
    fi

    local effective_url
    effective_url="$(curl -fsSL -o /dev/null -w '%{url_effective}' "${releases_url%/}/latest")"
    effective_url="${effective_url%/}"
    local tag="${effective_url##*/}"
    if [[ -n "$tag" && "$tag" != "latest" ]]; then
        echo "${releases_url%/}/download/${tag}"
    else
        echo "${releases_url%/}/latest/download"
    fi
}

main() {
    local no_autostart=0
    local bind_addr=""
    local req_version=""

    while [[ $# -gt 0 ]]; do
        case "$1" in
            --no-autostart)
                no_autostart=1
                shift
                ;;
            --bind)
                [[ $# -ge 2 ]] || fail "--bind requires an address argument"
                bind_addr="$2"
                shift 2
                ;;
            --bind=*)
                bind_addr="${1#*=}"
                [[ -n "$bind_addr" ]] || fail "--bind requires an address argument"
                shift
                ;;
            --version)
                [[ $# -ge 2 ]] || fail "--version requires a tag argument"
                req_version="$2"
                shift 2
                ;;
            --version=*)
                req_version="${1#*=}"
                [[ -n "$req_version" ]] || fail "--version requires a tag argument"
                shift
                ;;
            --help|-h)
                usage
                exit 0
                ;;
            *)
                echo "error: unknown option: $1" >&2
                echo "" >&2
                usage >&2
                exit 2
                ;;
        esac
    done

    command -v curl >/dev/null 2>&1 || fail "curl is required to install FocusCore sync server"

    local os arch asset_name
    os="$(detect_os)"
    arch="$(detect_arch)"
    asset_name="fcs-${os}-${arch}"

    local releases_url="${FOCUSCORE_RELEASES_URL:-https://github.com/vikas-kukreti/focuscore/releases}"
    local dl_base
    dl_base="$(resolve_download_base "$releases_url" "$req_version")"

    TMP_DIR="$(mktemp -d)"
    local sums_tmp="${TMP_DIR}/focuscore-server-SHA256SUMS"
    local bin_tmp="${TMP_DIR}/${asset_name}"

    echo "Downloading ${asset_name} and checksums..."
    curl -fsSL --retry 3 --retry-delay 1 -o "$sums_tmp" "${dl_base}/focuscore-server-SHA256SUMS"
    curl -fsSL --retry 3 --retry-delay 1 -o "$bin_tmp" "${dl_base}/${asset_name}"

    local expected_sha actual_sha
    expected_sha="$(lookup_expected_sha256 "$sums_tmp" "$asset_name")"
    if [[ ! "$expected_sha" =~ ^[0-9a-f]{64}$ ]]; then
        fail "valid SHA-256 entry for ${asset_name} not found in focuscore-server-SHA256SUMS"
    fi
    actual_sha="$(sha256_file "$bin_tmp")"
    if [[ "$actual_sha" != "$expected_sha" ]]; then
        fail "SHA-256 checksum mismatch for ${asset_name} (expected ${expected_sha}, got ${actual_sha})"
    fi
    echo "Checksum verified (${actual_sha:0:12}...)."

    local install_dir="${FCS_INSTALL_DIR:-${HOME}/.local/bin}"
    local install_path="${install_dir}/fcs"
    mkdir -p "$install_dir"

    if [[ -x "$install_path" ]]; then
        "$install_path" stop >/dev/null 2>&1 < /dev/null || true
    fi

    local staged="${install_dir}/.fcs.tmp.$$"
    cp "$bin_tmp" "$staged"
    chmod 0755 "$staged"
    mv -f "$staged" "$install_path"
    echo "Installed fcs to ${install_path}."

    local install_args=(install --yes)
    if [[ "$no_autostart" -eq 1 ]]; then
        install_args+=(--no-autostart)
    fi
    if [[ -n "$bind_addr" ]]; then
        install_args+=(--bind "$bind_addr")
    fi

    "$install_path" "${install_args[@]}" < /dev/null

    if [[ "$os" == "linux" ]] && is_wsl; then
        echo ""
        echo "WSL note: other devices on your LAN may need Windows port forwarding or Tailscale"
        echo "to reach the WSL2 VM, or run the native Windows server installer instead."
    fi

    case ":${PATH:-}:" in
        *":${install_dir}:"*) ;;
        *)
            echo ""
            echo "Note: ${install_dir} is not currently on your PATH. Add it to your shell profile:"
            echo "  export PATH=\"${install_dir}:\$PATH\""
            ;;
    esac
}

main "$@"
