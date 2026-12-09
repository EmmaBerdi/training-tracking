--liquibase formatted sql

-- Block kinds become rows, like session types: the six of the closed set stay as shared defaults
-- (user_id NULL), and every account can add kinds of its own with their own colour. kind_key names
-- a default for clients that predate kind ids and for the library's suggestions, which only ever
-- point at a default; an account's own kind has none.
--
-- block.kind becomes block.block_kind_id. Every block row is recreated by PUT /api/state anyway,
-- so the backfill carries all the column ever held. ON DELETE RESTRICT like day.session_type_id: an
-- own kind still used by a block is refused with a readable conflict by BlockKindService first.

--changeset emmaberdi:026-block-kind splitStatements:true endDelimiter:; dbms:postgresql
--comment Block kinds as rows: the six defaults plus each account's own.

CREATE TABLE block_kind (
    id          BIGSERIAL   PRIMARY KEY,
    external_id UUID        NOT NULL DEFAULT gen_random_uuid() CONSTRAINT uq_block_kind_external_id UNIQUE,
    user_id     BIGINT      REFERENCES "user"(id) ON DELETE CASCADE,
    kind_key    VARCHAR(32) CONSTRAINT uq_block_kind_key UNIQUE
                            CONSTRAINT chk_block_kind_key
                                CHECK (kind_key IN ('huefte', 'skill', 'kraft', 'explosiv', 'core', 'ausdauer')),
    label       VARCHAR(64) NOT NULL,
    color       VARCHAR(7)  NOT NULL CONSTRAINT chk_block_kind_color CHECK (color ~ '^#[0-9a-fA-F]{6}$'),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_block_kind_default_key CHECK ((user_id IS NULL) = (kind_key IS NOT NULL))
);

CREATE INDEX idx_block_kind_user ON block_kind(user_id);
CREATE UNIQUE INDEX uq_block_kind_global_label ON block_kind (lower(label)) WHERE user_id IS NULL;
CREATE UNIQUE INDEX uq_block_kind_user_label   ON block_kind (user_id, lower(label)) WHERE user_id IS NOT NULL;

-- The labels and colours the app has shown so far (BLOCK_KIND_LABEL, global.scss).
INSERT INTO block_kind (user_id, kind_key, label, color) VALUES
    (NULL, 'huefte',   'Hüfte',    '#f2c14e'),
    (NULL, 'skill',    'Skill',    '#5b9bc9'),
    (NULL, 'kraft',    'Kraft',    '#c6493e'),
    (NULL, 'explosiv', 'Explosiv', '#4e9e6a'),
    (NULL, 'core',     'Core',     '#8a8a94'),
    (NULL, 'ausdauer', 'Ausdauer', '#c08040');

ALTER TABLE block ADD COLUMN block_kind_id BIGINT REFERENCES block_kind(id) ON DELETE RESTRICT;
UPDATE block b SET block_kind_id = (SELECT k.id FROM block_kind k WHERE k.kind_key = b.kind);
ALTER TABLE block ALTER COLUMN block_kind_id SET NOT NULL;
CREATE INDEX idx_block_block_kind ON block(block_kind_id);

ALTER TABLE block DROP CONSTRAINT chk_block_kind;
ALTER TABLE block DROP COLUMN kind;

-- An own kind has no key to go back to; its blocks fall back to 'kraft'.
--rollback ALTER TABLE block ADD COLUMN kind VARCHAR(32);
--rollback UPDATE block b SET kind = COALESCE((SELECT k.kind_key FROM block_kind k WHERE k.id = b.block_kind_id), 'kraft');
--rollback ALTER TABLE block ALTER COLUMN kind SET NOT NULL;
--rollback ALTER TABLE block ADD CONSTRAINT chk_block_kind CHECK (kind IN ('huefte', 'skill', 'kraft', 'explosiv', 'core', 'ausdauer'));
--rollback DROP INDEX IF EXISTS idx_block_block_kind;
--rollback ALTER TABLE block DROP COLUMN block_kind_id;
--rollback DROP TABLE block_kind;
