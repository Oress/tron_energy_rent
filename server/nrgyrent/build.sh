mvn clean install -DskipTests
docker compose -f docker-compose-prod.yaml build
docker compose -f docker-compose-prod.yaml up --no-deps --force-recreate -d app