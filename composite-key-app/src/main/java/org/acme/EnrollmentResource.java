package org.acme;

import java.util.List;
import java.util.Map;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.panache.common.Sort;

@Path("/enrollments")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class EnrollmentResource {

    public record EnrollmentDTO(String studentId, String courseCode, Integer grade) {
        EnrollmentId id() {
            return new EnrollmentId(studentId, courseCode);
        }

        boolean valid() {
            return studentId != null && !studentId.isBlank()
                    && courseCode != null && !courseCode.isBlank() && grade != null;
        }
    }

    @GET
    public List<Enrollment> getAll() {
        return Enrollment.listAll(Sort.by("id.studentId", "id.courseCode"));
    }

    @GET
    @Path("/{studentId}/{courseCode}")
    public Response get(@PathParam("studentId") String studentId,
            @PathParam("courseCode") String courseCode) {
        EnrollmentId id = new EnrollmentId(studentId, courseCode);
        Enrollment enrollment = Enrollment.findById(id);
        return enrollment == null ? Response.status(404).build() : Response.ok(enrollment).build();
    }

    @POST
    @Transactional
    public Response create(EnrollmentDTO dto) {
        if (dto == null || !dto.valid()) {
            return Response.status(400).build();
        }
        EnrollmentId id = dto.id();
        if (Enrollment.findByIdOptional(id).isPresent()) {
            return Response.status(409).entity(Map.of("error", "Enrollment already exists.")).build();
        }
        Enrollment enrollment = new Enrollment(id, dto.grade());
        enrollment.persist();
        return Response.status(201).entity(enrollment).build();
    }

    @PUT
    @Path("/{studentId}/{courseCode}")
    @Transactional
    public Response update(@PathParam("studentId") String studentId,
            @PathParam("courseCode") String courseCode, EnrollmentDTO dto) {
        EnrollmentId id = new EnrollmentId(studentId, courseCode);
        if (dto == null || !dto.valid() || !id.equals(dto.id())) {
            return Response.status(400).build();
        }
        Enrollment enrollment = Enrollment.findById(id);
        if (enrollment == null) {
            return Response.status(404).build();
        }
        enrollment.grade = dto.grade();
        return Response.ok(enrollment).build();
    }

    @DELETE
    @Path("/{studentId}/{courseCode}")
    @Transactional
    public Response delete(@PathParam("studentId") String studentId,
            @PathParam("courseCode") String courseCode) {
        boolean deleted = Enrollment.deleteById(new EnrollmentId(studentId, courseCode));
        return deleted ? Response.noContent().build() : Response.status(404).build();
    }
}
