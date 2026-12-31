package com.homeread.module.book.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.homeread.common.api.ApiResponse;
import com.homeread.common.api.ErrorCode;
import com.homeread.common.exception.BusinessException;
import com.homeread.module.book.entity.Book;
import com.homeread.module.book.entity.Category;
import com.homeread.module.book.mapper.BookMapper;
import com.homeread.module.book.mapper.CategoryMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@Tag(name = "管理端-书籍分类管理")
@RestController
@RequestMapping("/api/admin/categories")
@RequiredArgsConstructor
public class AdminCategoryController {

    private final CategoryMapper categoryMapper;
    private final BookMapper bookMapper;

    @Operation(summary = "新增分类")
    @PostMapping
    public ApiResponse<Category> create(@RequestBody CategoryRequest req) {
        if (req.getName() == null || req.getName().isBlank()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "分类名称不能为空");
        }
        long exists = categoryMapper.selectCount(
                new LambdaQueryWrapper<Category>().eq(Category::getName, req.getName().trim())
        );
        if (exists > 0) {
            throw new BusinessException(ErrorCode.CONFLICT, "分类名称已存在");
        }
        Category c = new Category();
        c.setName(req.getName().trim());
        c.setSortOrder(req.getSortOrder() != null ? req.getSortOrder() : 100);
        categoryMapper.insert(c);
        return ApiResponse.ok(c);
    }

    @Operation(summary = "更新分类")
    @PutMapping("/{id}")
    public ApiResponse<Category> update(@PathVariable Long id, @RequestBody CategoryRequest req) {
        Category c = categoryMapper.selectById(id);
        if (c == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "分类不存在");
        }
        if (req.getName() != null && !req.getName().isBlank()) {
            c.setName(req.getName().trim());
        }
        if (req.getSortOrder() != null) {
            c.setSortOrder(req.getSortOrder());
        }
        categoryMapper.updateById(c);
        return ApiResponse.ok(c);
    }

    @Operation(summary = "删除分类（已关联书籍自动变为未分类）")
    @DeleteMapping("/{id}")
    @Transactional(rollbackFor = Exception.class)
    public ApiResponse<Void> delete(@PathVariable Long id) {
        bookMapper.update(null, new LambdaUpdateWrapper<Book>()
                .eq(Book::getCategoryId, id)
                .set(Book::getCategoryId, null));
        categoryMapper.deleteById(id);
        return ApiResponse.ok();
    }

    @Data
    public static class CategoryRequest {
        @NotBlank
        private String name;
        private Integer sortOrder;
    }
}
