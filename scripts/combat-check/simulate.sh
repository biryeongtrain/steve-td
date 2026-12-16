#!/bin/sh
set -eu
base=$(CDPATH= cd "$(dirname "$0")" && pwd)
exec "$base/semion-simulator" --catalog "$base/catalog" "$@"
