#!/usr/bin/env bash
# Only for the standalone local Compose stack. Keep the key off the backend volume.
set -euo pipefail
umask 077
if ! openssl x509 -in /sql-tls/sql.pem -noout -checkend 86400 2>/dev/null || [[ ! -s /sql-tls/sql.key ]]; then
  openssl req -newkey rsa:2048 -nodes -x509 -days 365 -subj /CN=sql \
    -addext 'subjectAltName=DNS:sql,DNS:localhost' -addext 'extendedKeyUsage=serverAuth' \
    -keyout /sql-tls/sql.key -out /sql-tls/sql.pem
fi
chown 10001:0 /sql-tls/sql.key /sql-tls/sql.pem
chmod 600 /sql-tls/sql.key /sql-tls/sql.pem

# Add the public certificate to a copy of the JDK's public CA store.
cp "$JAVA_HOME/lib/security/cacerts" /jdbc-trust/cacerts
keytool -importcert -noprompt -alias volnet-local-sql -file /sql-tls/sql.pem \
  -keystore /jdbc-trust/cacerts -storepass changeit
chmod 644 /jdbc-trust/cacerts
