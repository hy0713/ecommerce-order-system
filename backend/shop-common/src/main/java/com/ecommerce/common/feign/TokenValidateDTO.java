package com.ecommerce.common.feign;

import lombok.Data;

import java.io.Serializable;

@Data
public class TokenValidateDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String token;
}
