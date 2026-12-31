package com.homeread.module.reader.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.homeread.module.reader.entity.Bookmark;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface BookmarkMapper extends BaseMapper<Bookmark> {
}
