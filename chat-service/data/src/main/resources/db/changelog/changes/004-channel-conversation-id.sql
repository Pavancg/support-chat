ALTER TABLE channel ADD COLUMN conversation_id UUID;
UPDATE channel SET conversation_id = gen_random_uuid() WHERE conversation_id IS NULL;
ALTER TABLE channel ALTER COLUMN conversation_id SET NOT NULL;
ALTER TABLE channel ADD CONSTRAINT uk_channel_conversation_id UNIQUE (conversation_id);
