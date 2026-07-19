#!/bin/bash
# Kafka topic initialization script
# Creates all required topics for the recommendation system

BOOTSTRAP_SERVERS=${KAFKA_BOOTSTRAP_SERVERS:-"localhost:9092"}

until kafka-topics --bootstrap-server "$BOOTSTRAP_SERVERS" --list >/dev/null 2>&1; do
  echo "Waiting for Kafka at $BOOTSTRAP_SERVERS..."
  sleep 2
done

echo "============================================="
echo "  Creating Kafka topics..."
echo "============================================="

topics=(
  "user-behavior:3:1"
  "user-behavior-dlq:1:1"
  "hot-products:1:1"
  "user-profile:3:1"
  "product-profile:3:1"
  "user-history:3:1"
  "recommendation-log:3:1"
)

for topic_config in "${topics[@]}"; do
  IFS=':' read -r name partitions replication <<< "$topic_config"
  echo "Creating topic: $name (partitions=$partitions, replication=$replication)"
  kafka-topics --create \
    --bootstrap-server "$BOOTSTRAP_SERVERS" \
    --topic "$name" \
    --partitions "$partitions" \
    --replication-factor "$replication" \
    --if-not-exists 2>/dev/null
  echo "  -> Done"
done

echo ""
echo "============================================="
echo "  Topics created successfully!"
echo "============================================="
echo ""
echo "Listing all topics:"
kafka-topics --list --bootstrap-server "$BOOTSTRAP_SERVERS"
