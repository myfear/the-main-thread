package com.themainthread;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.annotation.security.RolesAllowed;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.panache.common.Sort;

@Path("/vendors")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed({ "procurement", "finance" })
public class VendorResource {
    private final FieldCipher cipher;

    public VendorResource(FieldCipher cipher) {
        this.cipher = cipher;
    }

    public record Registration(@NotBlank @Size(max = 100) String company,
            @NotNull @Pattern(regexp = "[A-Z]{2}") String country,
            @NotNull @Pattern(regexp = "[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}") String iban,
            @NotNull @Pattern(regexp = "[A-Z0-9-]{5,32}") String taxId) {
    }

    public record Summary(UUID id, String company, String country, String maskedIban) {
        static Summary of(Vendor vendor) {
            return new Summary(vendor.id, vendor.company, vendor.country, "•••• " + vendor.suffix);
        }
    }

    public record Banking(String iban, String taxId) {
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Transactional
    public Response register(@Valid @NotNull Registration input) {
        Vendor vendor = new Vendor();
        vendor.id = UUID.randomUUID();
        vendor.created = Instant.now();
        vendor.company = input.company().strip();
        vendor.country = input.country();
        vendor.encryptedIban = cipher.encrypt(vendor.id, "iban", input.iban());
        vendor.encryptedTaxId = cipher.encrypt(vendor.id, "taxId", input.taxId());
        vendor.suffix = input.iban().substring(input.iban().length() - 4);
        vendor.persist();
        return Response.status(Response.Status.CREATED).entity(Summary.of(vendor)).build();
    }

    @GET
    public List<Summary> list() {
        return Vendor.<Vendor>findAll(Sort.descending("created")).page(0, 50).list().stream()
                .map(Summary::of).toList();
    }

    @GET
    @Path("/{id}/banking")
    @RolesAllowed("finance")
    public Response banking(@PathParam("id") UUID id) {
        Vendor vendor = Vendor.findById(id);
        if (vendor == null) {
            throw new NotFoundException();
        }
        Banking result = new Banking(cipher.decrypt(id, "iban", vendor.encryptedIban),
                cipher.decrypt(id, "taxId", vendor.encryptedTaxId));
        return Response.ok(result).header("Cache-Control", "no-store").build();
    }
}
