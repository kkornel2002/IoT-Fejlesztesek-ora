# FIGYELEM: ez a Dockerfile NEM volt kipróbálva (a fejlesztés során a rendszer a Raspberry Pi-n, systemd service-ként fut,
# lásd edge/README.md). Ha használod, a hozzá tartozó MQTT brokert (Mosquitto) külön kell indítani, és az MQTT_HOST-ot arra kell állítani.
# A UDP-felderítés Docker bridge hálózaton nem biztos, hogy működik (broadcast); ilyenkor használd: --network host.
FROM python:3.12-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY src/edge.py .
ENV EDGE_DB_FILE=/data/edge.db
VOLUME /data
EXPOSE 5000/tcp 5005/udp
CMD ["python", "edge.py"]
