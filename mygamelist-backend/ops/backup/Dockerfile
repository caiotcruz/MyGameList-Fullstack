FROM postgres:15-bookworm
RUN apt-get update && apt-get install -y --no-install-recommends age python3 python3-psycopg2 \
    && rm -rf /var/lib/apt/lists/*
COPY backup.py reader.sql test_restore.py /opt/
USER postgres
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
ENTRYPOINT ["python3","/opt/backup.py"]
CMD ["schedule"]
