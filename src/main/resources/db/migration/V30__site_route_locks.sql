CREATE TABLE IF NOT EXISTS site_route_locks (
    id BIGSERIAL PRIMARY KEY,
    route_key VARCHAR(120) NOT NULL UNIQUE,
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    reason_code VARCHAR(40) NOT NULL DEFAULT 'MAINTENANCE',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/video', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/video');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/image', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/image');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/script', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/script');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/sales', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/sales');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/banner', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/banner');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/thread', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/thread');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/faceless', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/faceless');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/phongcach', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/phongcach');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/voice', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/voice');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/dialogue', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/dialogue');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/dub', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/dub');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/dub/batch', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/dub/batch');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/ai-editor', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/ai-editor');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/workflow', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/workflow');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/flow', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/flow');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/batch', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/batch');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/motion', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/motion');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/metadata', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/metadata');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/logo', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/logo');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/enhance', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/enhance');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/social', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/social');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/stitch', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/stitch');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/tools', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/tools');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/library', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/library');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/projects', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/projects');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/pricing', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/pricing');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/wallet', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/wallet');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/transactions', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/transactions');
INSERT INTO site_route_locks (route_key, locked, reason_code)
SELECT '/studio/profile', FALSE, 'MAINTENANCE'
WHERE NOT EXISTS (SELECT 1 FROM site_route_locks WHERE route_key = '/studio/profile');
