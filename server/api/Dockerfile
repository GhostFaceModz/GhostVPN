FROM python:3.12-slim

WORKDIR /app
COPY app.py /app/app.py

# The invite file is a mounted volume. The process stays root inside this
# unprivileged sidecar so it can create /data on first boot. Nothing publishes
# this container's port; Caddy is the only public door.
ENV PYTHONUNBUFFERED=1
EXPOSE 8080
USER root
CMD ["python", "-u", "/app/app.py"]
