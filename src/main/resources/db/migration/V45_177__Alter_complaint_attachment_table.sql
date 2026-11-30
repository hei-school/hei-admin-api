DO
$$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_name = 'complaint_attachment' AND column_name = 'creation_datetime')
        AND NOT EXISTS (SELECT 1 FROM information_schema.columns
                         WHERE table_name = 'complaint_attachment' AND column_name = 'created_at') THEN
        ALTER TABLE complaint_attachment RENAME COLUMN creation_datetime TO created_at;
    END IF;
END
$$;

ALTER TABLE complaint_attachment
    ADD COLUMN IF NOT EXISTS content_type VARCHAR;

UPDATE complaint_attachment
SET content_type = 'application/octet-stream'
WHERE content_type IS NULL;

ALTER TABLE complaint_attachment
    ALTER COLUMN content_type SET NOT NULL;

DO
$$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM complaint_attachment WHERE uploaded_by_id IS NULL) THEN
        ALTER TABLE complaint_attachment ALTER COLUMN uploaded_by_id SET NOT NULL;
    END IF;
END
$$;
