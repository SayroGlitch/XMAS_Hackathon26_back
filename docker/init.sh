#!/usr/bin/env bash
set -eu
[[ "$DB_NAME" =~ ^[a-zA-Z][a-zA-Z0-9_]{0,62}$ ]] || exit 2
[[ "$DB_USERNAME" =~ ^[a-zA-Z][a-zA-Z0-9_]{0,62}$ ]] || exit 2
[[ "$DB_PASSWORD" =~ ^[a-zA-Z0-9_@%+=.!-]{16,100}$ ]] || exit 2
case "${DB_NAME,,}" in master|msdb|model|tempdb) exit 2;; esac
case "${DB_USERNAME,,}" in sa|dbo|guest) exit 2;; esac
exec /opt/mssql-tools18/bin/sqlcmd -S sql -U sa -C -b -i /init/bootstrap.sql
