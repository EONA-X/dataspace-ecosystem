-- Contrôle avant migration EDC 0.15 -> 0.18.1, à lancer sur CHAQUE base d'un environnement (dev, uat, prd).
-- Lecture seule : aucun INSERT, UPDATE, DELETE ni DDL. Sans danger sur une base en production.
--
-- Usage : psql "<url de la base>" -f 2026-11-24-edc-0.18-preflight.sql 2>&1 | tee preflight-<base>.txt
-- Une même base peut contenir les tables de plusieurs runtimes (control-plane, identity-hub, issuer-service...) :
-- chaque contrôle s'applique seulement si ses tables existent ; une requête sur une table ou une colonne absente
-- affiche une erreur "does not exist" sans conséquence. Les lignes "BLOQUANT" empêcheraient la migration.

SELECT '=== 1. Version du schéma ===' AS section;
SELECT version, description, success, installed_on
FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 6;

SELECT '=== 2. Forme des tables (0.15 = pas encore migré, 0.16+ = déjà migré) ===' AS section;
SELECT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'edc_transfer_process' AND column_name = 'resource_manifest') AS transfer_process_forme_0_15,
       EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema()
               AND table_name = 'participant_context' AND column_name = 'api_token_alias') AS participant_context_forme_0_15;

SELECT '=== 3. Contrôle de V20261113.1 (control-plane) : données de provisioning, supprimées par 0.16 ===' AS section;
-- Sur une base déjà en forme 0.16+, ces colonnes n'existent plus : "column does not exist" est normal (sans objet).
SELECT count(*) AS transferts_avec_provisioning,
       CASE WHEN count(*) > 0 THEN 'BLOQUANT : la migration refuserait de démarrer' ELSE 'OK' END AS etat
FROM edc_transfer_process
WHERE (resource_manifest IS NOT NULL
       AND jsonb_typeof(resource_manifest::jsonb -> 'definitions') = 'array'
       AND jsonb_array_length(resource_manifest::jsonb -> 'definitions') > 0)
   OR (provisioned_resource_set IS NOT NULL
       AND jsonb_typeof(provisioned_resource_set::jsonb -> 'resources') = 'array'
       AND jsonb_array_length(provisioned_resource_set::jsonb -> 'resources') > 0)
   OR (deprovisioned_resources IS NOT NULL
       AND jsonb_typeof(deprovisioned_resources::jsonb) = 'array'
       AND jsonb_array_length(deprovisioned_resources::jsonb) > 0);

SELECT '=== 4. Contrôle de V20261113.2 (identity-hub) : participant_context sans DID ===' AS section;
-- Sur une base déjà en forme 0.16+, la colonne did n'existe plus : "column does not exist" est normal (sans objet).
SELECT count(*) AS participant_context_total,
       count(*) FILTER (WHERE did IS NULL) AS sans_did,
       CASE WHEN count(*) FILTER (WHERE did IS NULL) > 0 THEN 'BLOQUANT : la migration refuserait de démarrer' ELSE 'OK' END AS etat
FROM participant_context;

SELECT '--- DID en double dans participant_context (0 ligne = OK) : V20261113.2 ajoute UNIQUE (identity), la migration échouerait avec "duplicate key" ---' AS section;
-- En 0.15 la colonne did n'est pas unique : un participant recréé peut laisser deux lignes avec le même DID.
SELECT did,
       count(*) AS nb,
       string_agg(participant_context_id, ', ' ORDER BY participant_context_id) AS participant_context_ids,
       'BLOQUANT : la migration échouerait sur ADD UNIQUE (identity)' AS etat
FROM participant_context
WHERE did IS NOT NULL
GROUP BY did
HAVING count(*) > 1
ORDER BY 1;

SELECT '--- États de participant_context : V20261113.3 convertit 0/1/2 en 100/200/300, tout autre code fait planter le runtime au démarrage ---' AS section;
SELECT state,
       count(*) AS nb,
       CASE WHEN state IN (0, 1, 2) THEN 'converti par V20261113.3 (forme 0.15)'
            WHEN state IN (100, 200, 300) THEN 'déjà en forme 0.16+'
            ELSE 'BLOQUANT : code inconnu, NullPointerException au démarrage' END AS etat
FROM participant_context
GROUP BY state
ORDER BY state;

SELECT '=== 5. DID documents stockés (identity-hub) ===' AS section;
SELECT count(*) AS did_documents FROM did_resources;

SELECT '--- Adresse DSP publiée (DSPMessaging) : versionnée ou non ---' AS section;
SELECT participant_context_id,
       s ->> 'serviceEndpoint' AS dsp_endpoint,
       CASE WHEN s ->> 'serviceEndpoint' ~ '/2025-1/?$' THEN 'versionnée' ELSE 'SANS VERSION' END AS etat
FROM did_resources, jsonb_array_elements(did_document::jsonb -> 'service') AS s
WHERE s ->> 'type' = 'DSPMessaging'
ORDER BY 1;

SELECT '--- Points d''entrée credential-service / issuer-service : id de participant encodé en base64 (réécrit par V20261116.4) ---' AS section;
SELECT count(*) AS documents_avec_id_base64
FROM did_resources
WHERE did_document::text LIKE '%/participants/'
   || translate(rtrim(replace(encode(convert_to(participant_context_id, 'UTF8'), 'base64'), E'\n', ''), '='), '+/', '-_') || '%';

SELECT '--- DID documents sans participant_context_id : V20261116.4 ne peut pas les réécrire, 404 puis 401 chez les contreparties (à corriger à la main) ---' AS section;
SELECT did, left(did_document::text, 80) AS debut_du_document
FROM did_resources
WHERE participant_context_id IS NULL
  AND did_document::text LIKE '%/participants/%'
ORDER BY 1;

SELECT '=== 6. Credentials (identity-hub) : à comparer avant et après migration ===' AS section;
SELECT participant_context_id, vc_state, count(*) AS nb
FROM credential_resource GROUP BY 1, 2 ORDER BY 1, 2;
SELECT state, count(*) AS nb FROM edc_holder_credentialrequest GROUP BY 1 ORDER BY 1;

SELECT '=== 7. Volumes (control-plane) : à comparer avant et après migration ===' AS section;
SELECT 'edc_contract_agreement' AS table_name, count(*) AS nb FROM edc_contract_agreement
UNION ALL SELECT 'edc_contract_negotiation', count(*) FROM edc_contract_negotiation
UNION ALL SELECT 'edc_transfer_process', count(*) FROM edc_transfer_process
UNION ALL SELECT 'edc_asset', count(*) FROM edc_asset
UNION ALL SELECT 'edc_policydefinitions', count(*) FROM edc_policydefinitions
UNION ALL SELECT 'edc_contract_definitions', count(*) FROM edc_contract_definitions;
SELECT state, count(*) AS nb FROM edc_transfer_process GROUP BY 1 ORDER BY 1;

SELECT '=== 8. Verrous en cours (edc_lease non expirés) : un runtime qui tient un verrou bloque la migration d''un autre ===' AS section;
SELECT leased_by, to_timestamp(leased_at / 1000) AS pris_le, lease_duration
FROM edc_lease WHERE (leased_at + lease_duration) > (extract(epoch FROM now()) * 1000)::bigint;

SELECT '=== Fin du contrôle ===' AS section;
