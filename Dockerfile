FROM eclipse-temurin:21-jdk

WORKDIR /app

COPY src ./src
COPY public ./public
COPY data ./data

RUN mkdir -p out && javac -d out src/com/projectari/voting/*.java

ENV PORT=8080

EXPOSE 8080

CMD ["java", "-cp", "out", "com.projectari.voting.ElectionServer"]
