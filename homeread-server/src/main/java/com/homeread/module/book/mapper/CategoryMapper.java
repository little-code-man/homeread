package com.homeread.module.book.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homeread.module.book.entity.Category;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CategoryMapper extends BaseMapper<Category> {
}
