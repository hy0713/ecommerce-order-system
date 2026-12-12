package com.ecommerce.common.feign;

import lombok.Data;

import java.io.Serializable;

@Data
public class TokenValidateResult implements Serializable {

    private static final long serialVersionUID = 1L;

    private boolean valid;

    private Long userId;

    private String role;
}
