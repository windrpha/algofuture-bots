package com.algofuture.strategychat.infrastructure.rest;

import io.quarkus.resteasy.reactive.server.EndpointDisabled;
import com.algofuture.shared.infrastructure.rest.CorsHelper;
import com.algofuture.strategychat.application.service.StrategyChatService;
import com.algofuture.strategychat.domain.model.ChatReply;
import com.algofuture.strategychat.domain.model.Language;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.Map;
import java.util.Optional;

/**
 * The strategy chat for the UI. Every call returns the whole {@link ChatReply}: chat line, questions and rules panel.
 * <pre>
 * POST /bots/strategy-chat                  {"language": "es"|"en"} → new session (greeting, empty panel; default es)
 * GET  /bots/strategy-chat/{id}             → current state
 * POST /bots/strategy-chat/{id}/messages    {"text": "..."}                    free text (may call Claude)
 * POST /bots/strategy-chat/{id}/answers     {"field": "stop", "value": "WICK"} button id, or a typed number/time
 * POST /bots/strategy-chat/{id}/rules       {"targetR": "3", "exitTime": ""}   panel edits ("" clears)
 * POST /bots/strategy-chat/{id}/freeze      → freezes the rules (409 while something is missing)
 * </pre>
 */
@EndpointDisabled(name = "bots.api.enabled", stringValue = "false", disableIfMissing = true)
@Path("/strategy-chat")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class StrategyChatResource {

    public record StartBody(String language) {
    }

    public record MessageBody(String text) {
    }

    public record AnswerBody(String field, String value) {
    }

    private final StrategyChatService service;

    public StrategyChatResource(StrategyChatService service) {
        this.service = service;
    }

    @POST
    public Response start(StartBody body) {
        Language language = Language.fromCode(body == null ? null : body.language());
        return CorsHelper.apply(Response.ok(service.start(language))).build();
    }

    @GET
    @Path("/{id}")
    public Response view(@PathParam("id") String id) {
        return respond(service.view(id));
    }

    @POST
    @Path("/{id}/messages")
    public Response message(@PathParam("id") String id, MessageBody body) {
        return respond(service.text(id, body == null ? null : body.text()));
    }

    @POST
    @Path("/{id}/answers")
    public Response answer(@PathParam("id") String id, AnswerBody body) {
        if (body == null || body.field() == null) {
            return CorsHelper.apply(Response.status(Response.Status.BAD_REQUEST)).build();
        }
        return respond(service.answer(id, body.field(), body.value()));
    }

    @POST
    @Path("/{id}/rules")
    public Response rules(@PathParam("id") String id, Map<String, String> edits) {
        return respond(service.edit(id, edits == null ? Map.of() : edits));
    }

    @POST
    @Path("/{id}/freeze")
    public Response freeze(@PathParam("id") String id) {
        Optional<ChatReply> r = service.freeze(id);
        if (r.isPresent() && r.get().state() != ChatReply.State.FROZEN) {
            return CorsHelper.apply(Response.status(Response.Status.CONFLICT).entity(r.get())).build();
        }
        return respond(r);
    }

    /** Browser preflight for the JSON POSTs. */
    @OPTIONS
    @Path("{any: .*}")
    public Response preflight() {
        return CorsHelper.apply(Response.ok()).build();
    }

    private static Response respond(Optional<ChatReply> r) {
        return CorsHelper.apply(r.map(Response::ok).orElseGet(() -> Response.status(Response.Status.NOT_FOUND))).build();
    }
}
