#!/bin/sh
set -eu
umask 077
mkdir -p .keycloak
chmod 700 .keycloak
cd .keycloak
if [ ! -f bootstrap.env ]; then
    admin=$(openssl rand -hex 24)
    password=$(openssl rand -hex 24)
    {
        printf 'KC_BOOTSTRAP_ADMIN_USERNAME=local-admin\n'
        printf 'KC_BOOTSTRAP_ADMIN_PASSWORD=%s\n' "$admin"
        printf 'KC_HTTPS_KEY_STORE_PASSWORD=%s\n' "$password"
    } > bootstrap.env
fi
export KC_HTTPS_KEY_STORE_PASSWORD="$(sed -n 's/^KC_HTTPS_KEY_STORE_PASSWORD=//p' bootstrap.env)"
test -n "$KC_HTTPS_KEY_STORE_PASSWORD"
if [ ! -f localhost.p12 ]; then
    tmp=$(mktemp -d ./tls.XXXXXX)
    trap 'rm -rf "$tmp"' EXIT
    openssl req -x509 -newkey rsa:3072 -nodes -days 366 -subj '/CN=Java Events Local CA' \
        -addext basicConstraints=critical,CA:TRUE,pathlen:0 -addext keyUsage=critical,keyCertSign \
        -keyout "$tmp/ca.key" -out ca.crt
    openssl req -new -newkey rsa:3072 -nodes -subj '/CN=localhost' \
        -keyout "$tmp/server.key" -out "$tmp/server.csr"
    cat > "$tmp/extensions" <<'EOF'
basicConstraints=critical,CA:FALSE
subjectAltName=DNS:localhost,IP:127.0.0.1
extendedKeyUsage=serverAuth
keyUsage=critical,digitalSignature,keyEncipherment
EOF
    openssl x509 -req -in "$tmp/server.csr" -CA ca.crt -CAkey "$tmp/ca.key" \
        -set_serial 1 -days 365 -extfile "$tmp/extensions" -out localhost.crt
    openssl pkcs12 -export -in localhost.crt -inkey "$tmp/server.key" -certfile ca.crt \
        -name localhost -passout env:KC_HTTPS_KEY_STORE_PASSWORD -out "$tmp/localhost.p12"
    mv "$tmp/localhost.p12" localhost.p12
fi
# The container UID can read this encrypted bind mount. The parent stays private.
chmod 644 localhost.p12
if [ ! -f truststore.p12 ]; then
    keytool -importcert -noprompt -alias localhost -file ca.crt \
        -storetype PKCS12 -keystore truststore.p12 -storepass:env KC_HTTPS_KEY_STORE_PASSWORD \
        -J-Dkeystore.pkcs12.certProtectionAlgorithm=NONE -J-Dkeystore.pkcs12.macAlgorithm=NONE
fi
