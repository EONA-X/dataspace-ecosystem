package org.eclipse.edc.test.system;

public class LocalProvider extends AbstractParticipant {

    public static final String ASSET_ID_REST_API = "rest-api";
    public static final String ASSET_ID_REST_API_DOMAIN = "rest-api-domain";
    public static final String ASSET_ID_FAILURE_REST_API = "failure-rest-api";
    public static final String ASSET_ID_REST_API_EMBEDDED_QUERY_PARAMS = "rest-api-embedded-query-params";
    public static final String EMBEDDED_QUERY_PARAM = "someEmbeddedQueryParam";
    public static final String ASSET_ID_REST_API_OAUTH2 = "rest-api-oauth2";
    public static final String POLICY_RESTRICTED_API = "restricted-api";
    public static final String ASSET_ID_REST_20_SEC_API = "rest-api-20s";
    public static final String ASSET_ID_KAFKA_STREAM = "kafka-stream";
    public static final String ASSET_ID_KAFKA_STREAM_SSL = "kafka-stream-ssl-only";
    public static final String ASSET_ID_KAFKA_PROXY_TEST = "kafka-proxy-test";
    public static final String OAUTH2_CLIENT_SECRET_KEY = "oauth-secret";
    public static final String OAUTH2_CLIENT_SECRET = "supersecret";
    public static final String ASSET_ID_REST_API_ROUTE_DOMAIN_RESTRICTED = "rest-api-route-domain-restricted";
    public static final String ASSET_ID_REST_API_TRAVEL_DOMAIN_RESTRICTED = "rest-api-travel-domain-restricted";
    public static final String ASSET_ID_REST_API_EXPIRED = "rest-api-expired";
    public static final String ASSET_ID_REST_API_GENERIC_IN = "rest-api-generic-in";
    public static final String ASSET_ID_REST_API_GENERIC_EQ_STRICT = "rest-api-generic-eq-strict";
    public static final String ASSET_ID_REST_API_GENERIC_EQ_FULL_MEMBER = "rest-api-generic-eq-full-member";
    public static final String ASSET_ID_REST_API_GENERIC_NONE_OF = "rest-api-generic-none-of";
    public static final String ASSET_ID_REST_API_GENERIC_NONE_OF_EXCLUDED = "rest-api-generic-none-of-excluded";
    public static final String ASSET_ID_REST_API_PROFILE_NS_NONE_OF = "rest-api-profile-ns-none-of";
    public static final String ASSET_ID_REST_API_PROFILE_NS_NONE_OF_EXCLUDED = "rest-api-profile-ns-none-of-excluded";
    public static final String ASSET_ID_REST_API_TDAC_TERMS = "rest-api-tdac-terms";
    public static final String ASSET_ID_REST_API_DELETE_WITHIN_24H = "rest-api-delete-within-24h";

    @Override
    protected String name() {
        return "provider";
    }

}
