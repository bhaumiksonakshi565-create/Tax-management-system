FROM eclipse-temurin:21-jdk
WORKDIR /app
COPY . .
RUN mkdir -p out && javac -encoding UTF-8 -d out src/*.java
CMD ["java", "-cp", "out", "Server"]
