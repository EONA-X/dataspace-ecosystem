-- EDC 0.16.0 -> 0.17.0: participant context id in the service endpoints of the stored DID documents.
--
-- The credential service and issuer service endpoints end with /participants/<participant context id>.
-- 0.16 expected that id base64url encoded in the path and decoded it; 0.17 uses the path segment as is. A
-- 0.16 DID document still points at the encoded form, so every counterparty fails the presentation query
-- with 404 ObjectNotFound and answers 401 to the catalog and negotiation requests.
--
-- The encoded id is rewritten to the plain one. Idempotent: a document already holding the plain id, or
-- created by 0.17, matches nothing. This set runs in the issuer-service runtime too: no-op when the table
-- does not exist.

DO $$
BEGIN
    IF to_regclass('did_resources') IS NOT NULL THEN
        UPDATE did_resources
        SET did_document = replace(did_document::text,
                '/participants/' || translate(rtrim(replace(encode(convert_to(participant_context_id, 'UTF8'), 'base64'), E'\n', ''), '='), '+/', '-_'),
                '/participants/' || participant_context_id)::json
        WHERE did_document::text LIKE '%/participants/'
            || translate(rtrim(replace(encode(convert_to(participant_context_id, 'UTF8'), 'base64'), E'\n', ''), '='), '+/', '-_') || '%';
    END IF;
END
$$;
