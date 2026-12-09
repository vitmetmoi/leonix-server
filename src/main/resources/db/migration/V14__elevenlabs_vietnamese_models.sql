-- Ensure ElevenLabs models with native Vietnamese ('vi') support exist alongside
-- elevenlabs/multilingual-v2 (which only supports 29 languages and rejects language_code='vi').
-- Explicitly provides created_at / updated_at for PostgreSQL schemas created via Hibernate ddl-auto.

INSERT INTO ai_models (
    id, name, provider_id, service_type, capabilities, avatar_url,
    is_active, is_maintenance, display_order, created_at, updated_at
)
SELECT
    'elevenlabs/eleven-v3',
    'ElevenLabs Eleven v3',
    'elevenlabs',
    'VOICE',
    '{"description":"Giọng đọc giàu biểu cảm, hỗ trợ Tiếng Việt (vi) và 10 cảm xúc.","supportsEmotions":true,"supportsSrt":true}',
    (SELECT MAX(m.avatar_url) FROM ai_models m WHERE m.id = 'elevenlabs/multilingual-v2'),
    TRUE,
    FALSE,
    1,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM ai_providers WHERE id = 'elevenlabs')
  AND NOT EXISTS (
      SELECT 1 FROM ai_models m
      WHERE LOWER(m.id) IN ('elevenlabs/eleven-v3', 'elevenlabs/eleven_v3', 'elevenlabs/v3', 'eleven_v3')
  );

INSERT INTO ai_models (
    id, name, provider_id, service_type, capabilities, avatar_url,
    is_active, is_maintenance, display_order, created_at, updated_at
)
SELECT
    'elevenlabs/flash-v2.5',
    'ElevenLabs Flash v2.5',
    'elevenlabs',
    'VOICE',
    '{"description":"Ưu tiên tốc độ phản hồi nhanh, hỗ trợ Tiếng Việt (0,5 credit/ký tự).","supportsEmotions":false,"supportsSrt":true}',
    (SELECT MAX(m.avatar_url) FROM ai_models m WHERE m.id = 'elevenlabs/multilingual-v2'),
    TRUE,
    FALSE,
    2,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM ai_providers WHERE id = 'elevenlabs')
  AND NOT EXISTS (
      SELECT 1 FROM ai_models m
      WHERE LOWER(m.id) IN ('elevenlabs/flash-v2.5', 'elevenlabs/eleven-flash-v2.5', 'elevenlabs/eleven_flash_v2_5', 'eleven_flash_v2_5')
  );

UPDATE ai_models
SET display_order = 3, updated_at = CURRENT_TIMESTAMP
WHERE id = 'elevenlabs/multilingual-v2' AND display_order = 5;

-- Attach elevenlabs/eleven-v3 and elevenlabs/flash-v2.5 to the same active TTS dispatch group as multilingual-v2
INSERT INTO ai_capabilities (model_id, capability_code, name, dispatch_group_id, is_active, created_at, updated_at)
SELECT
    'elevenlabs/eleven-v3',
    'tts',
    'Text to Speech',
    (SELECT MAX(c.dispatch_group_id) FROM ai_capabilities c WHERE c.model_id = 'elevenlabs/multilingual-v2' AND LOWER(c.capability_code) = 'tts' AND c.dispatch_group_id IS NOT NULL),
    TRUE,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM ai_models WHERE id = 'elevenlabs/eleven-v3')
  AND EXISTS (SELECT 1 FROM ai_capabilities c WHERE c.model_id = 'elevenlabs/multilingual-v2' AND LOWER(c.capability_code) = 'tts' AND c.dispatch_group_id IS NOT NULL)
  AND NOT EXISTS (SELECT 1 FROM ai_capabilities c WHERE c.model_id = 'elevenlabs/eleven-v3' AND LOWER(c.capability_code) = 'tts');

INSERT INTO ai_capabilities (model_id, capability_code, name, dispatch_group_id, is_active, created_at, updated_at)
SELECT
    'elevenlabs/flash-v2.5',
    'tts',
    'Text to Speech',
    (SELECT MAX(c.dispatch_group_id) FROM ai_capabilities c WHERE c.model_id = 'elevenlabs/multilingual-v2' AND LOWER(c.capability_code) = 'tts' AND c.dispatch_group_id IS NOT NULL),
    TRUE,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM ai_models WHERE id = 'elevenlabs/flash-v2.5')
  AND EXISTS (SELECT 1 FROM ai_capabilities c WHERE c.model_id = 'elevenlabs/multilingual-v2' AND LOWER(c.capability_code) = 'tts' AND c.dispatch_group_id IS NOT NULL)
  AND NOT EXISTS (SELECT 1 FROM ai_capabilities c WHERE c.model_id = 'elevenlabs/flash-v2.5' AND LOWER(c.capability_code) = 'tts');

-- Seed PER_1K_CHARS pricing tiers matching multilingual-v2 (or baseline 2.00 / 1.00)
INSERT INTO ai_model_pricing (model_id, capability_code, price_unit, sell_price, cost_price, created_at, updated_at)
SELECT
    'elevenlabs/eleven-v3',
    'tts',
    COALESCE((SELECT MAX(p.price_unit) FROM ai_model_pricing p WHERE p.model_id = 'elevenlabs/multilingual-v2'), 'PER_1K_CHARS'),
    COALESCE((SELECT MAX(p.sell_price) FROM ai_model_pricing p WHERE p.model_id = 'elevenlabs/multilingual-v2'), 2.00),
    COALESCE((SELECT MAX(p.cost_price) FROM ai_model_pricing p WHERE p.model_id = 'elevenlabs/multilingual-v2'), 1.00),
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM ai_models WHERE id = 'elevenlabs/eleven-v3')
  AND NOT EXISTS (SELECT 1 FROM ai_model_pricing p WHERE p.model_id = 'elevenlabs/eleven-v3');

INSERT INTO ai_model_pricing (model_id, capability_code, price_unit, sell_price, cost_price, created_at, updated_at)
SELECT
    'elevenlabs/flash-v2.5',
    'tts',
    COALESCE((SELECT MAX(p.price_unit) FROM ai_model_pricing p WHERE p.model_id = 'elevenlabs/multilingual-v2'), 'PER_1K_CHARS'),
    COALESCE((SELECT ROUND(MAX(p.sell_price) * 0.5, 2) FROM ai_model_pricing p WHERE p.model_id = 'elevenlabs/multilingual-v2'), 1.00),
    COALESCE((SELECT ROUND(MAX(p.cost_price) * 0.5, 2) FROM ai_model_pricing p WHERE p.model_id = 'elevenlabs/multilingual-v2'), 0.50),
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
WHERE EXISTS (SELECT 1 FROM ai_models WHERE id = 'elevenlabs/flash-v2.5')
  AND NOT EXISTS (SELECT 1 FROM ai_model_pricing p WHERE p.model_id = 'elevenlabs/flash-v2.5');
