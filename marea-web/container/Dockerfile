# ffmpeg y ffprobe estáticos: yt-dlp los usa para unir video y audio y para sacar MP3.
FROM mwader/static-ffmpeg:7.1 AS ffmpeg

FROM python:3.13-slim
COPY --from=ffmpeg /ffmpeg /ffprobe /usr/local/bin/

# yt-dlp con sus extras por defecto, y Deno: YouTube necesita un motor de JavaScript.
# El secreto "ca" solo existe al compilar detrás de un proxy; no queda en la imagen.
RUN --mount=type=secret,id=ca,required=false \
    if [ -f /run/secrets/ca ]; then export PIP_CERT=/run/secrets/ca; fi; \
    pip install --no-cache-dir "yt-dlp[default]" deno

WORKDIR /app
COPY servidor.py .

ENV PYTHONUNBUFFERED=1 PUERTO=8080
EXPOSE 8080
CMD ["python", "servidor.py"]
