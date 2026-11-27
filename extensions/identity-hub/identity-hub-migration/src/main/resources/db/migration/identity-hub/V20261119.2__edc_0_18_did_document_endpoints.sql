-- EDC 0.17.0 -> 0.18.1: version segment of the issuer service endpoint in the stored DID documents.
--
-- The IssuerService endpoint ends with /issuance/<version>/participants/<participant context id>. 0.18 serves the
-- DCP issuer API under /v1beta (it was /v1alpha), so a 0.17 DID document makes every holder get a 404 when it
-- requests a credential from the issuer.
--
-- /v1alpha is rewritten to /v1beta. Idempotent: a document already on /v1beta, or created by 0.18, matches
-- nothing. This set runs in the issuer-service runtime too: no-op when the table does not exist.

DO $$
BEGIN
    IF to_regclass('did_resources') IS NOT NULL THEN
        UPDATE did_resources
        SET did_document = replace(did_document::text, '/issuance/v1alpha/participants/', '/issuance/v1beta/participants/')::json
        WHERE did_document::text LIKE '%/issuance/v1alpha/participants/%';
    END IF;
END
$$;
