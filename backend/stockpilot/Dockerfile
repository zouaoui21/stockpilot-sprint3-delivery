# Build-and-test image for StockPilot (used by the "tests" service of docker-compose.yml).
# StockPilot is a JavaFX desktop application, so it is not run inside a container:
# this image compiles the project and runs the whole test suite, including the
# JavaFX FXML test (on a virtual X display) and the MySQL integration tests.
FROM maven:3.9-eclipse-temurin-25

# Virtual display + native libraries required by JavaFX on Linux
RUN apt-get update \
 && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
      xvfb xauth libgtk-3-0t64 libxtst6 libxxf86vm1 libgl1 \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Download dependencies first so they are cached between builds
COPY pom.xml .
RUN mvn -B -q dependency:go-offline || true

COPY src ./src

# Compile now so build errors show up during "docker compose build"
RUN mvn -B -q test-compile

CMD ["xvfb-run", "-a", "mvn", "-B", "test", "-Dstockpilot.db.integration=true"]
