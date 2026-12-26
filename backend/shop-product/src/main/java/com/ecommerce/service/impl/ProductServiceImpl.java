package com.ecommerce.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.ecommerce.product.dto.ProductDTO;
import com.ecommerce.product.dto.ProductQueryDTO;
import com.ecommerce.product.entity.ProductCategory;
import com.ecommerce.product.entity.ProductInfo;
import com.ecommerce.common.exception.BusinessException;
import com.ecommerce.common.feign.*;
import com.ecommerce.product.util.RedisUtil;
import com.ecommerce.common.vo.ProductVO;
import com.ecommerce.mapper.*;
import com.ecommerce.service.ProductService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import static com.ecommerce.common.constant.RedisKeyConstant.*;
import static com.ecommerce.common.result.ResultCode.*;

@Service
@Slf4j
public class ProductServiceImpl implements ProductService {
    private final ProductInfoMapper products;
    private final ProductCategoryMapper categories;
    private final RedisUtil cache;
    private final Inventory inventory;

    public ProductServiceImpl(ProductInfoMapper products, ProductCategoryMapper categories,
                              RedisUtil cache, StockOperationMapper operations) {
        this.products = products;
        this.categories = categories;
        this.cache = cache;
        this.inventory = new Inventory(products, operations, this::invalidate);
    }

    public Page<ProductVO> page(ProductQueryDTO query) {
        var where = Wrappers.<ProductInfo>lambdaQuery()
                .like(StringUtils.hasText(query.getKeyword()), ProductInfo::getName, query.getKeyword())
                .eq(query.getStatus()!=null, ProductInfo::getStatus, query.getStatus())
                .ge(query.getMinPrice()!=null, ProductInfo::getPrice, query.getMinPrice())
                .le(query.getMaxPrice()!=null, ProductInfo::getPrice, query.getMaxPrice())
                .orderByDesc(ProductInfo::getCreateTime).orderByDesc(ProductInfo::getId);
        if (query.getCategoryId()!=null) {
            var ids = new HashSet<Long>();
            ids.add(query.getCategoryId());
            var children = categories.selectList(Wrappers.<ProductCategory>lambdaQuery()
                    .select(ProductCategory::getId).eq(ProductCategory::getParentId,query.getCategoryId()));
            children.forEach(c -> ids.add(c.getId()));
            where.in(ProductInfo::getCategoryId, ids);
        }
        var rows = products.selectPage(new Page<ProductInfo>(query.getPageNum(), query.getPageSize()), where);
        var result = new Page<ProductVO>(rows.getCurrent(), rows.getSize(), rows.getTotal());
        result.setRecords(describe(rows.getRecords()));
        return result;
    }

    private List<ProductVO> describe(List<ProductInfo> rows) {
        if (rows.isEmpty()) return List.of();
        var ids = rows.stream().map(ProductInfo::getCategoryId).collect(Collectors.toSet());
        Map<Long,String> names = new HashMap<>();
        categories.selectBatchIds(ids).forEach(c -> names.put(c.getId(), c.getName()));
        return rows.stream().map(p -> {
            var view = BeanUtil.copyProperties(p, ProductVO.class);
            view.setCategoryName(names.get(p.getCategoryId()));
            return view;
        }).toList();
    }

    public List<ProductVO> listByIds(List<Long> ids) {
        return ids.isEmpty() ? List.of() : describe(products.selectBatchIds(ids));
    }

    private ProductInfo require(Long id) {
        ProductInfo row = products.selectById(id);
        if (row == null) throw new BusinessException(PRODUCT_NOT_FOUND);
        return row;
    }

    public ProductVO detailFresh(Long id) {
        return describe(List.of(require(id))).get(0);
    }

    public ProductVO detail(Long id) {
        String key = PRODUCT_DETAIL_PREFIX + id;
        String json = cache.get(key);
        if ("EMPTY".equals(json)) throw new BusinessException(PRODUCT_NOT_FOUND);
        if (json != null) {
            var hit = cache.readObject(json, ProductVO.class);
            if (hit != null) return hit;
        }
        var product = products.selectById(id);
        if (product == null) {
            cache.set(key, "EMPTY", EMPTY_CACHE_EXPIRE_SECONDS, TimeUnit.SECONDS);
            throw new BusinessException(PRODUCT_NOT_FOUND);
        }
        var view = describe(List.of(product)).get(0);
        cache.setObject(key, view, PRODUCT_DETAIL_EXPIRE_SECONDS);
        return view;
    }

    private void invalidate(Long id) {
        Runnable evict = () -> {
            try { cache.delete(PRODUCT_DETAIL_PREFIX + id); }
            catch (RuntimeException ex) { log.warn("商品缓存清理失败 id={}", id, ex); }
        };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) evict.run();
        else TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            public void afterCommit() { evict.run(); }
        });
    }

    private void fill(ProductInfo row, ProductDTO input) {
        if (categories.selectById(input.getCategoryId()) == null) throw new BusinessException(CATEGORY_NOT_FOUND);
        row.setName(input.getName());
        row.setCategoryId(input.getCategoryId());
        row.setPrice(input.getPrice());
        row.setStock(input.getStock());
        row.setDescription(input.getDescription());
        row.setIcon(input.getIcon());
        if (input.getStatus()!=null) row.setStatus(input.getStatus());
    }

    @Transactional
    public Long add(ProductDTO input) {
        var row = new ProductInfo();
        row.setStatus(1);
        row.setVersion(0);
        fill(row, input);
        products.insert(row);
        return row.getId();
    }

    private void save(ProductInfo row) {
        if (products.updateById(row)!=1) throw editConflict();
        invalidate(row.getId());
    }

    private BusinessException editConflict() {
        return new BusinessException(STOCK_CONFLICT, "商品信息或库存已变化，请刷新商品列表后重新编辑");
    }

    @Transactional
    public void update(Long id, ProductDTO input) {
        var row = require(id);
        if (input.getVersion() == null || !input.getVersion().equals(row.getVersion())) throw editConflict();
        fill(row, input);
        save(row);
    }

    @Transactional
    public void updateStatus(Long id, Integer status) {
        if (status == null || status < 0 || status > 1) throw new BusinessException(PARAM_ERROR);
        var row = require(id);
        row.setStatus(status);
        save(row);
    }

    @Transactional
    public void delete(Long id) {
        if (products.selectByIdForUpdate(id) == null) throw new BusinessException(PRODUCT_NOT_FOUND);
        if (products.hasUnpaidOrder(id)) throw new BusinessException(PRODUCT_AWAITING_PAYMENT);
        if (products.hasUnsettledDeduction(id)) throw new BusinessException(PRODUCT_STOCK_PENDING);
        if (products.deleteById(id)!=1) throw new BusinessException(PRODUCT_NOT_FOUND);
        invalidate(id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockDeductResult deductStock(StockDeductDTO input) {
        return inventory.deduct(input);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void restoreStock(StockRestoreDTO input) {
        inventory.restore(input);
    }
}
