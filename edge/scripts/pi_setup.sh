# Raspberry Pi 3B beállítása: csatlakozás a Google Pixel hotspotjához + MQTT + NTP + edge.py
# A routert a Pixel játssza (hotspot); a Pi egyszerű kliens. Futtatás a Pi-n, SSH-ból:
#     sudo env WIFI_SSID='<hotspot neve>' WIFI_PASS='<hotspot jelszava>' bash pi_setup.sh
# Előfeltétel: Raspberry Pi OS Lite (Bookworm vagy újabb, NetworkManager) és internet a csomagokhoz.
set -euo pipefail

# A hotspot adatai környezeti változóból jönnek (NEM kerülnek a repositoryba); ugyanezeket kapják az ESP-k a secrets.h-ban.
SSID="${WIFI_SSID:-}"
PASS="${WIFI_PASS:-}"
[ -n "$SSID" ] && [ -n "$PASS" ] || { echo "Add meg: sudo env WIFI_SSID='...' WIFI_PASS='...' bash $0"; exit 1; }
SCRIPT_DIR="$(dirname "$(readlink -f "$0")")"
EDGE_SRC="$SCRIPT_DIR/../src/edge.py"       # az edge.py a repositoryban: edge/src/edge.py
APP_DIR="/home/${SUDO_USER:-pi}/termosztat"
RUN_USER="${SUDO_USER:-pi}"

[ "$(id -u)" = 0 ] || { echo "sudo-val futtasd"; exit 1; }
command -v nmcli >/dev/null || { echo "Nincs NetworkManager: Bookworm+ Raspberry Pi OS kell"; exit 1; }
[ ${#PASS} -ge 8 ] || { echo "A jelszo legalabb 8 karakter"; exit 1; }

echo "== Hosztnev: EdgePi"
hostnamectl set-hostname EdgePi || true

echo "== Csomagok"
apt-get update
DEBIAN_FRONTEND=noninteractive apt-get install -y \
  mosquitto mosquitto-clients python3-flask python3-paho-mqtt chrony fake-hwclock

echo "== WiFi orszagkod, rfkill"
raspi-config nonint do_wifi_country HU || true
rfkill unblock wifi || true

echo "== Csatlakozás a Pixel hotspotjához (wlan0, mindig újracsatlakozik)"
nmcli con delete pixel-hotspot >/dev/null 2>&1 || true
nmcli con add type wifi ifname wlan0 con-name pixel-hotspot ssid "$SSID" \
  wifi-sec.key-mgmt wpa-psk wifi-sec.psk "$PASS" \
  connection.autoconnect yes connection.autoconnect-retries 0 connection.autoconnect-priority 100
nmcli con up pixel-hotspot || echo "A hotspot most nem elérhető; ha bekapcsolod a Pixelen, magától csatlakozik."

echo "== Mosquitto (MQTT broker)"
cat > /etc/mosquitto/conf.d/termosztat.conf <<EOC
listener 1883
allow_anonymous true
EOC
systemctl enable --now mosquitto
systemctl restart mosquitto

echo "== NTP szerver (chrony): az ESP-k tőle kérnek időt"
mkdir -p /etc/chrony/conf.d
cat > /etc/chrony/conf.d/termosztat.conf <<EOC
allow
local stratum 10
EOC
systemctl enable --now chrony
systemctl restart chrony

echo "== edge.py szolgaltatas"
mkdir -p "$APP_DIR" /etc/termosztat
if [ -f "$EDGE_SRC" ] && [ "$(readlink -f "$EDGE_SRC")" != "$(readlink -f "$APP_DIR/edge.py")" ]; then
  cp "$EDGE_SRC" "$APP_DIR/edge.py"
elif [ -f "./edge.py" ] && [ "$(readlink -f ./edge.py)" != "$(readlink -f "$APP_DIR/edge.py")" ]; then
  cp ./edge.py "$APP_DIR/edge.py"
fi
chown -R "$RUN_USER":"$RUN_USER" "$APP_DIR"
cat > /etc/systemd/system/edge.service <<EOC
[Unit]
Description=Termosztat edge
After=network.target mosquitto.service
Wants=mosquitto.service

[Service]
WorkingDirectory=$APP_DIR
EnvironmentFile=-/etc/termosztat/edge.env
ExecStart=/usr/bin/python3 $APP_DIR/edge.py
Restart=always
RestartSec=3
User=$RUN_USER

[Install]
WantedBy=multi-user.target
EOC
systemctl daemon-reload
if [ -f "$APP_DIR/edge.py" ]; then
  systemctl enable --now edge
else
  echo "Masold az edge.py-t ide: $APP_DIR, majd: sudo systemctl enable --now edge"
fi

echo
echo "Kesz. A Pi cime a hotspoton valtozhat: az ESP-k es az app UDP-vel (5005) megkeresik."
echo "Ellenorzes:  ip -4 addr show wlan0 ; systemctl status mosquitto chrony edge ; chronyc tracking"
