#!/usr/bin/env bash
# Terminal rendering helpers. Sourced by demo.sh, never executed directly.

# Colors are disabled when the output is not a terminal or when NO_COLOR is set.
if [[ -t 1 && -z "${NO_COLOR:-}" ]]; then
  BOLD=$'\033[1m'; DIM=$'\033[2m'
  RED=$'\033[31m'; GREEN=$'\033[32m'; YELLOW=$'\033[33m'; CYAN=$'\033[36m'
  RESET=$'\033[0m'
else
  # shellcheck disable=SC2034
  BOLD=''; DIM=''; RED=''; GREEN=''; YELLOW=''; CYAN=''; RESET=''
fi

# Every block of output is indented by two spaces, like the tables and phase lines of the demos.
readonly RULE_WIDTH=64

# rule: horizontal separator, indented and dimmed.
rule() {
  local line
  printf -v line '%*s' "$RULE_WIDTH" ''
  printf '  %s%s%s\n' "$DIM" "${line// /─}" "$RESET"
}

# banner <title> <subtitle>: accent bar, bold title, subtitle wrapped under the title.
banner() {
  local line
  printf '\n  %s▌%s %s%s%s\n' "$CYAN" "$RESET" "$BOLD" "$1" "$RESET"
  while IFS= read -r line; do
    printf '    %s%s%s\n' "$DIM" "$line" "$RESET"
  done < <(fold -s -w $(( RULE_WIDTH - 2 )) <<< "$2")
  rule
}

step() { printf '\n  %s%s%s\n' "$BOLD$CYAN" "$1" "$RESET"; }
note() { printf '%s%s%s\n' "$DIM" "$1" "$RESET"; }
ok()   { printf '  %s✔ %s%s\n' "$BOLD$GREEN" "$1" "$RESET"; }
ko()   { printf '  %s✘ %s%s\n' "$BOLD$RED" "$1" "$RESET"; }
die()  { printf '  %s✘ %s%s\n' "$BOLD$RED" "$1" "$RESET" >&2; exit 1; }

# cell <color> <width> <text>: pads the plain text first, then colors it, so ANSI codes never break alignment.
cell() { printf '%s%-*s%s ' "$1" "$2" "$3" "$RESET"; }

# metric <dot color> <label> <value color> <value>: one dashboard line, a status dot, a dim label, a bold value.
metric() {
  printf '  %s●%s  ' "$1" "$RESET"
  cell "$DIM" 30 "$2"
  printf '%s%s%s\n' "$3" "$4" "$RESET"
}

# money <cents>: 100000 -> 1000.00
money() { printf '%d.%02d' $(( $1 / 100 )) $(( $1 % 100 )); }

require_tools() {
  local tool
  for tool in "$@"; do
    command -v "$tool" > /dev/null 2>&1 || die "Missing required tool: $tool"
  done
}

# Single-line progress, rewritten in place. Silent when the output is not a terminal.
progress() { if [[ -t 1 ]]; then printf '\r\033[K%s' "$1"; fi; }
clear_progress() { if [[ -t 1 ]]; then printf '\r\033[K'; fi; }