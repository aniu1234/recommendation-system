import json
import os
import random
import time
import uuid
from datetime import datetime

from kafka import KafkaProducer

servers = os.getenv("KAFKA_BOOTSTRAP_SERVERS", "localhost:9092")
event_rate = max(1, int(os.getenv("EVENT_RATE", "20")))
topic = os.getenv("KAFKA_TOPIC", "user-behavior")

producer = KafkaProducer(
    bootstrap_servers=servers,
    value_serializer=lambda value: json.dumps(value).encode("utf-8"),
    key_serializer=lambda value: value.encode("utf-8"),
    linger_ms=20,
    batch_size=32768,
)

actions = ["browse", "click", "recommend_click", "collect", "purchase", "dislike"]
action_weights = [50, 25, 8, 10, 5, 2]
scenes = ["home-feed", "detail-related", "cart-upsell", "search-rank"]
colors = ["black", "white", "green", "gold", "silver", "blue"]
origins = ["china", "japan", "italy", "germany", "usa", "korea"]
styles = ["minimalist", "luxury", "sport", "classic", "outdoor", "business"]
age_groups = ["18-25", "26-35", "36-45", "46+"]
genders = ["female", "male", "unknown"]

sent = 0
try:
    while True:
        user_id = f"user_{random.randint(1000, 2600)}"
        product_id = random.randint(1, 72)
        event = {
            "eventId": f"evt-{uuid.uuid4()}",
            "userId": user_id,
            "productId": product_id,
            "categoryId": (product_id - 1) % 6 + 1,
            "action": random.choices(actions, weights=action_weights, k=1)[0],
            "scene": random.choice(scenes),
            "timestamp": int(time.time() * 1000),
            "eventTime": datetime.utcnow().isoformat() + "Z",
            "color": random.choice(colors),
            "origin": random.choice(origins),
            "style": random.choice(styles),
            "ageGroup": random.choice(age_groups),
            "gender": random.choice(genders),
            "price": round(random.uniform(99, 1999), 2),
        }
        producer.send(topic, key=user_id, value=event)
        sent += 1
        if sent % event_rate == 0:
            producer.flush(timeout=10)
        time.sleep(1 / event_rate)
finally:
    producer.flush(timeout=10)
    producer.close()
