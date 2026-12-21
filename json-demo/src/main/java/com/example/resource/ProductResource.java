package com.example.resource;

import java.util.List;
import java.util.Map;

import com.example.model.ProductJ;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/api/products")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ProductResource {
    @GET
    @Path("{id}")
    public ProductJ getProduct(@PathParam("id") Long id) {
        return new ProductJ(id, "Laptop", 999.99, 50);
    }

    @POST
    public Map<String, Object> create(ProductJ product) {
        if (product == null || product.getName() == null || product.getPrice() == null) {
            throw new BadRequestException("Supply name and unit_price");
        }
        return Map.of(
                "message", "Product created",
                "name", product.getName(),
                "price", product.getPrice());
    }

    @GET
    public List<ProductJ> list() {
        return List.of(
                new ProductJ(1L, "Laptop", 999.99, 50),
                new ProductJ(2L, "Mouse", 29.99, 200));
    }
}
