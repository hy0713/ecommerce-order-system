package com.ecommerce.common.dto;

import lombok.Data;
import javax.validation.constraints.*;

@Data
public class OrderCreateDTO {
    @NotNull(message = "收货地址不能为空")
    private Long addressId;

    @NotBlank(message = "结算请求号不能为空")
    @Pattern(regexp = "[A-Za-z0-9_-]{1,64}", message = "结算请求号格式错误")
    private String requestId;

    @Positive(message = "商品 ID 必须大于 0")
    private Long buyNowProductId;
    @Min(1)
    @Max(999)
    private Integer buyNowQuantity;

    @AssertTrue(message = "立即购买需同时指定商品和数量")
    public boolean isPurchaseModeValid() {
        return (buyNowProductId == null) == (buyNowQuantity == null);
    }
}
