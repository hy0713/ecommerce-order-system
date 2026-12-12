package com.ecommerce.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ecommerce.order.entity.OrderDetail;
import com.ecommerce.order.entity.OrderMaster;
import com.ecommerce.order.enums.OrderStatusEnum;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.order.vo.OrderItemVO;
import com.ecommerce.order.vo.OrderVO;
import com.ecommerce.mapper.OrderDetailMapper;
import com.ecommerce.mapper.OrderMasterMapper;
import lombok.RequiredArgsConstructor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import static com.ecommerce.common.result.ResultCode.*;

@RequiredArgsConstructor
final class OrderQueries {
    private final OrderMasterMapper orders;
    private final OrderDetailMapper lines;

    OrderMaster find(Long owner, Long id) {
        var order = orders.selectById(id);
        if (order == null) throw new BusinessException(ORDER_NOT_FOUND);
        if (owner != null && !owner.equals(order.getUserId())) throw new BusinessException(FORBIDDEN);
        return order;
    }

    List<OrderDetail> items(String number) {
        return lines.selectList(Wrappers.<OrderDetail>lambdaQuery().eq(OrderDetail::getOrderNo, number));
    }

    OrderVO view(OrderMaster order, List<OrderDetail> rows) {
        var view = BeanUtil.copyProperties(order, OrderVO.class);
        var state = OrderStatusEnum.of(order.getOrderStatus());
        view.setOrderStatusDesc(state == null ? "未知状态" : state.getDesc());
        view.setItems(rows.stream().map(row -> BeanUtil.copyProperties(row, OrderItemVO.class)).toList());
        return view;
    }

    Page<OrderVO> page(Long owner, Integer status, int page, int size) {
        if (page<1 || size<1 || size>200) throw new BusinessException(PARAM_ERROR);
        var where = Wrappers.<OrderMaster>lambdaQuery().eq(owner!=null,OrderMaster::getUserId,owner)
                .eq(status!=null,OrderMaster::getOrderStatus,status)
                .orderByDesc(OrderMaster::getCreateTime).orderByDesc(OrderMaster::getId);
        var rows = orders.selectPage(new Page<OrderMaster>(page,size), where);
        var result = new Page<OrderVO>(page,size,rows.getTotal());
        if (rows.getRecords().isEmpty()) return result;
        var numbers = rows.getRecords().stream().map(OrderMaster::getOrderNo).toList();
        var grouped = lines.selectList(Wrappers.<OrderDetail>lambdaQuery().in(OrderDetail::getOrderNo,numbers))
                .stream().collect(Collectors.groupingBy(OrderDetail::getOrderNo));
        result.setRecords(rows.getRecords().stream()
                .map(o -> view(o,grouped.getOrDefault(o.getOrderNo(),List.of()))).toList());
        return result;
    }

    Map<String,Object> stats(long pending) {
        LocalDate today = LocalDate.now();
        Map<Integer,Long> counts = new HashMap<>();
        long total = 0, daily = 0;
        BigDecimal sales = BigDecimal.ZERO, todaySales = BigDecimal.ZERO;
        for (var row : orders.summarize(today.atStartOfDay())) {
            counts.put(row.getOrderStatus(), row.getOrderCount());
            if (row.getOrderStatus()==OrderStatusEnum.CANCELED.getCode()) continue;
            total += row.getOrderCount();
            daily += row.getTodayCount();
            sales = sales.add(row.getAmount());
            todaySales = todaySales.add(row.getTodayAmount());
        }
        var start = today.minusDays(29);
        Map<LocalDate,BigDecimal> amounts = new HashMap<>();
        orders.salesTrend(start.atStartOfDay()).forEach(p -> amounts.put(p.getSaleDay(),p.getAmount()));
        var trend = start.datesUntil(today.plusDays(1)).map(day -> Map.of(
                "date", day.toString(), "amount", amounts.getOrDefault(day,BigDecimal.ZERO))).toList();
        return Map.of("totalOrders",total,"todayOrders",daily,"totalSales",sales,"todaySales",todaySales,
                "trend",trend,"statusCounts",counts,"pendingCompensations",pending);
    }
}
