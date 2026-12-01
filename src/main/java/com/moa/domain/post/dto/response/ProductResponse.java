package com.moa.domain.post.dto.response;

import com.moa.domain.post.entity.Product;
import com.moa.domain.post.entity.ProductStatus;

public record ProductResponse(Long productId, String itemNo, String name, int price, ProductStatus status) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(product.getId(), product.getItemNo(), product.getName(),
                product.getPrice(), product.getStatus());
    }
}
