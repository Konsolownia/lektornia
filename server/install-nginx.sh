#!/bin/bash
# Adds lektornia.mixidthesilly.dev to nginx. Run with sudo. Restores everything if the test fails.
set -u
[ "$(id -u)" = 0 ] || { echo "Run it with sudo."; exit 1; }
CONF=/etc/nginx/nginx.conf
SITE=/etc/nginx/lektornia.conf
HERE=$(cd "$(dirname "$0")" && pwd)
STAMP=$(date +%Y%m%d-%H%M%S)
cp -a "$CONF" "$CONF.bak-$STAMP" || exit 1
echo "Backup: $CONF.bak-$STAMP"
[ -f "$SITE" ] && cp -a "$SITE" "$SITE.bak-$STAMP"
install -m 644 -o root -g root "$HERE/lektornia.conf" "$SITE"
if ! grep -q "include $SITE;" "$CONF"; then
  sed -i "s#^\( *\)include /etc/nginx/nextcloud.conf;#&\n\1include $SITE;#" "$CONF"
fi
if grep -q "include $SITE;" "$CONF" && nginx -t; then
  systemctl reload nginx && echo "DONE: lektornia.mixidthesilly.dev added to nginx."
else
  echo "FAILED - restoring the backup, nothing changed."
  cp -a "$CONF.bak-$STAMP" "$CONF"
  if [ -f "$SITE.bak-$STAMP" ]; then cp -a "$SITE.bak-$STAMP" "$SITE"; else rm -f "$SITE"; fi
  exit 1
fi
