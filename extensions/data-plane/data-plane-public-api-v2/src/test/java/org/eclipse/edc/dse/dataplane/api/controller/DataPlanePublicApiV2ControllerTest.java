/*
 *  Copyright (c) 2022 Amadeus
 *
 *  This program and the accompanying materials are made available under the
 *  terms of the Apache License, Version 2.0 which is available at
 *  https://www.apache.org/licenses/LICENSE-2.0
 *
 *  SPDX-License-Identifier: Apache-2.0
 *
 *  Contributors:
 *       Amadeus - initial API and implementation
 *       Bayerische Motoren Werke Aktiengesellschaft (BMW AG) - improvements
 *
 */

package org.eclipse.edc.dse.dataplane.api.controller;

import io.restassured.specification.RequestSpecification;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import jakarta.ws.rs.container.ContainerResponseFilter;
import jakarta.ws.rs.core.Response;
import org.eclipse.dse.edc.spi.telemetryagent.BillingRequestProperties;
import org.eclipse.edc.connector.dataplane.spi.iam.DataPlaneAuthorizationService;
import org.eclipse.edc.connector.dataplane.spi.pipeline.DataSource;
import org.eclipse.edc.connector.dataplane.spi.pipeline.PipelineService;
import org.eclipse.edc.connector.dataplane.spi.pipeline.StreamFailure;
import org.eclipse.edc.connector.dataplane.spi.pipeline.StreamResult;
import org.eclipse.edc.connector.dataplane.spi.resolver.DataAddressResolver;
import org.eclipse.edc.connector.dataplane.util.sink.AsyncStreamingDataSink;
import org.eclipse.edc.junit.annotations.ApiTest;
import org.eclipse.edc.spi.result.Result;
import org.eclipse.edc.spi.types.domain.DataAddress;
import org.eclipse.edc.spi.types.domain.transfer.DataFlowStartMessage;
import org.eclipse.edc.web.jersey.testfixtures.RestControllerTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static io.restassured.http.ContentType.JSON;
import static jakarta.ws.rs.core.HttpHeaders.AUTHORIZATION;
import static java.util.concurrent.CompletableFuture.completedFuture;
import static java.util.concurrent.CompletableFuture.failedFuture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.isA;
import static org.hamcrest.CoreMatchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ApiTest
class DataPlanePublicApiV2ControllerTest extends RestControllerTestBase {

    private final PipelineService pipelineService = mock();
    private final DataAddressResolver dataAddressResolver = mock();
    private final DataPlaneAuthorizationService authorizationService = mock();
    private final Function<String, Optional<String>> agreementIdResolver = mock();

    private final AtomicReference<Object> capturedResolvedAgreementId = new AtomicReference<>();

    @BeforeEach
    void setup() {
        when(authorizationService.authorize(anyString(), anyMap()))
                .thenReturn(Result.success(testDestAddress()));
        // Default stub only, to avoid NPEs on unrelated tests -- see tests below for resolver cases.
        when(agreementIdResolver.apply(anyString())).thenReturn(Optional.empty());
    }

    @Test
    void should_returnBadRequest_if_missingAuthorizationHeader() {
        baseRequest()
                .post("/any")
                .then()
                .statusCode(Response.Status.UNAUTHORIZED.getStatusCode())
                .body("errors[0]", is("Missing Authorization Header"));
    }

    @Test
    void shouldNotReturn302_whenUrlWithoutTrailingSlash() {
        baseRequest()
                .post("")
                .then()
                .statusCode(not(302));
    }

    @Test
    void should_returnForbidden_if_tokenValidationFails() {
        var token = UUID.randomUUID().toString();
        when(authorizationService.authorize(anyString(), anyMap())).thenReturn(Result.failure("token is not valid"));

        baseRequest()
                .header(AUTHORIZATION, token)
                .post("/any")
                .then()
                .statusCode(Response.Status.FORBIDDEN.getStatusCode())
                .contentType(JSON)
                .body("errors.size()", is(1));

        verify(authorizationService).authorize(eq(token), anyMap());
    }

    @Test
    void should_returnInternalServerError_if_transferFails() {
        var token = UUID.randomUUID().toString();
        var errorMsg = UUID.randomUUID().toString();
        when(dataAddressResolver.resolve(any())).thenReturn(Result.success(testDestAddress()));
        when(pipelineService.transfer(any(), any()))
                .thenReturn(completedFuture(StreamResult.error(errorMsg)));

        baseRequest()
                .header(AUTHORIZATION, token)
                .when()
                .post("/any")
                .then()
                .statusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                .contentType(JSON)
                .body("errors[0]", is(errorMsg));
    }
    
    @Test
    void should_returnListOfErrorsAsResponse_if_anythingFails() {
        var token = UUID.randomUUID().toString();
        var firstErrorMsg = UUID.randomUUID().toString();
        var secondErrorMsg = UUID.randomUUID().toString();

        when(dataAddressResolver.resolve(any())).thenReturn(Result.success(testDestAddress()));
        when(pipelineService.transfer(any(), any()))
                .thenReturn(completedFuture(StreamResult.failure(new StreamFailure(List.of(firstErrorMsg, secondErrorMsg), StreamFailure.Reason.GENERAL_ERROR))));

        baseRequest()
                .header(AUTHORIZATION, token)
                .when()
                .post("/any")
                .then()
                .statusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                .contentType(JSON)
                .body("errors", isA(List.class))
                .body("errors[0]", is(firstErrorMsg))
                .body("errors[1]", is(secondErrorMsg));
    }

    @Test
    void should_returnInternalServerError_if_transferThrows() {
        var token = UUID.randomUUID().toString();
        var errorMsg = UUID.randomUUID().toString();
        when(dataAddressResolver.resolve(any())).thenReturn(Result.success(testDestAddress()));
        when(pipelineService.transfer(any(DataFlowStartMessage.class), any()))
                .thenReturn(failedFuture(new RuntimeException(errorMsg)));

        baseRequest()
                .header(AUTHORIZATION, token)
                .when()
                .post("/any")
                .then()
                .statusCode(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode())
                .contentType(JSON)
                .body("errors[0]", is("Unhandled exception occurred during data transfer: " + errorMsg));
    }

    @Test
    void shouldStreamSourceToResponse() {
        when(dataAddressResolver.resolve(any())).thenReturn(Result.success(testDestAddress()));
        when(pipelineService.transfer(any(), any())).thenAnswer(i -> {
            ((AsyncStreamingDataSink) i.getArgument(1)).transfer(new TestDataSource("application/something", "data"));
            return CompletableFuture.completedFuture(StreamResult.success());
        });

        var responseBody = baseRequest()
                .header(AUTHORIZATION, UUID.randomUUID().toString())
                .when()
                .post("/any?foo=bar")
                .then()
                .log().ifError()
                .statusCode(Response.Status.OK.getStatusCode())
                .contentType("application/something")
                .extract().body().asString();

        assertThat(responseBody).isEqualTo("data");
        var requestCaptor = ArgumentCaptor.forClass(DataFlowStartMessage.class);
        verify(pipelineService).transfer(requestCaptor.capture(), any());
        var request = requestCaptor.getValue();
        assertThat(request.getDestinationDataAddress().getType()).isEqualTo(AsyncStreamingDataSink.TYPE);
        assertThat(request.getSourceDataAddress().getType()).isEqualTo("test");
        assertThat(request.getProperties()).containsEntry("method", "POST").containsEntry("pathSegments", "any").containsEntry("queryParams", "foo=bar");
    }

    @Test
    void should_resolveAgreementIdServerSide_whenResolverReturnsOne() {
        // Non-DSE consumer shape: no Contract-Id header anywhere in this request.
        var token = UUID.randomUUID().toString();
        var agreementId = "agreement-" + UUID.randomUUID();
        when(agreementIdResolver.apply(token)).thenReturn(Optional.of(agreementId));
        when(dataAddressResolver.resolve(any())).thenReturn(Result.success(testDestAddress()));
        when(pipelineService.transfer(any(), any())).thenAnswer(i -> {
            ((AsyncStreamingDataSink) i.getArgument(1)).transfer(new TestDataSource("application/something", "data"));
            return CompletableFuture.completedFuture(StreamResult.success());
        });

        baseRequest()
                .header(AUTHORIZATION, token)
                .post("/any")
                .then()
                .statusCode(Response.Status.OK.getStatusCode());

        assertThat(capturedResolvedAgreementId.get()).isEqualTo(agreementId);
    }

    @Test
    void should_notFailRequest_whenResolverReturnsNothing() {
        // Must not become a new fail-closed bug: authorize() already granted access.
        var token = UUID.randomUUID().toString();
        when(agreementIdResolver.apply(token)).thenReturn(Optional.empty());
        when(dataAddressResolver.resolve(any())).thenReturn(Result.success(testDestAddress()));
        when(pipelineService.transfer(any(), any())).thenAnswer(i -> {
            ((AsyncStreamingDataSink) i.getArgument(1)).transfer(new TestDataSource("application/something", "data"));
            return CompletableFuture.completedFuture(StreamResult.success());
        });

        baseRequest()
                .header(AUTHORIZATION, token)
                .post("/any")
                .then()
                .statusCode(Response.Status.OK.getStatusCode());

        assertThat(capturedResolvedAgreementId.get()).isNull();
    }

    @Override
    protected Object controller() {
        return new DataPlanePublicApiV2Controller(pipelineService, Executors.newSingleThreadExecutor(), authorizationService, agreementIdResolver);
    }

    @Override
    protected Object additionalResource() {
        return (ContainerResponseFilter) (ContainerRequestContext requestContext, ContainerResponseContext responseContext) ->
                capturedResolvedAgreementId.set(requestContext.getProperty(BillingRequestProperties.RESOLVED_AGREEMENT_ID_PROPERTY));
    }

    private RequestSpecification baseRequest() {
        return given()
                .baseUri("http://localhost:" + port)
                .when();
    }

    private DataAddress testDestAddress() {
        return DataAddress.Builder.newInstance().type("test").build();
    }

    private record TestDataSource(String mediaType, String data) implements DataSource, DataSource.Part {

        @Override
        public StreamResult<Stream<Part>> openPartStream() {
            return StreamResult.success(Stream.of(this));
        }

        @Override
        public String name() {
            return "test";
        }

        @Override
        public InputStream openStream() {
            return new ByteArrayInputStream(data.getBytes());
        }

    }

}
