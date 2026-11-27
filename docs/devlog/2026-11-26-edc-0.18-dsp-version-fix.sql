-- Versionne l'adresse DSP publiée dans les DID documents de l'identity-hub : .../cp/dsp -> .../cp/dsp/2025-1.
-- En 0.18.1 seule l'adresse versionnée répond ; aucune migration Flyway ne la réécrit.
--
-- ÉCRIT : modifie did_resources. À lancer après le snapshot de la base, dans une transaction (-1), une base à la fois :
--   psql -1 -f 2026-11-26-edc-0.18-dsp-version-fix.sql "<url de la base>"
-- Vérifier avant et après avec la section « Adresse DSP publiée » de 2026-11-24-edc-0.18-preflight.sql.
-- Idempotent : une adresse déjà versionnée n'est pas touchée (testé sur PostgreSQL 16 : 2 lignes modifiées au premier
-- passage, 0 au second ; les autres services du document et leur ordre sont conservés).
-- À coupler avec le passage de edc.dsp.well-known-path.enabled à false sur le federated catalog 0.16 (plan, étape 6bis).

UPDATE did_resources r
SET did_document = (
    jsonb_set(
        r.did_document::jsonb,
        '{service}',
        (SELECT jsonb_agg(
                    CASE WHEN s ->> 'type' = 'DSPMessaging' AND (s ->> 'serviceEndpoint') !~ '/2025-1/?$'
                         THEN jsonb_set(s, '{serviceEndpoint}', to_jsonb(rtrim(s ->> 'serviceEndpoint', '/') || '/2025-1'))
                         ELSE s END
                    ORDER BY ord)
         FROM jsonb_array_elements(r.did_document::jsonb -> 'service') WITH ORDINALITY AS t(s, ord))
    )
)::json
WHERE EXISTS (SELECT 1
              FROM jsonb_array_elements(r.did_document::jsonb -> 'service') s
              WHERE s ->> 'type' = 'DSPMessaging' AND (s ->> 'serviceEndpoint') !~ '/2025-1/?$');
