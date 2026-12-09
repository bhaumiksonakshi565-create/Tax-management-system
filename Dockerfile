FROM eclipse-temurin:21-jdk
RUN apt-get update && apt-get install -y socat && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY . .
RUN mkdir -p out && javac -encoding UTF-8 -d out src/*.java
CMD sh -c "java -cp out Server & sleep 2 && socat TCP-LISTEN:${PORT:-10000},fork,reuseaddr,bind=0.0.0.0 TCP:127.0.0.1:8080"
