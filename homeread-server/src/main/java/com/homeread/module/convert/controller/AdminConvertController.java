package com.homeread.module.convert.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.homeread.common.api.ApiResponse;
import com.homeread.common.api.PageResult;
import com.homeread.module.convert.entity.ConvertTask;
import com.homeread.module.convert.mapper.ConvertTaskMapper;
import com.homeread.module.convert.service.ConvertTaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "管理端-串行格式转换队列")
@RestController
@RequestMapping("/api/admin/convert-tasks")
@RequiredArgsConstructor
public class AdminConvertController {

    private final ConvertTaskMapper convertTaskMapper;
    private final ConvertTaskService convertTaskService;

    @Operation(summary = "分页查看格式转换任务队列")
    @GetMapping
    public ApiResponse<PageResult<ConvertTask>> pageTasks(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        Page<ConvertTask> result = convertTaskMapper.selectPage(
                new Page<>(page, size),
                new LambdaQueryWrapper<ConvertTask>().orderByDesc(ConvertTask::getId)
        );
        return ApiResponse.ok(PageResult.of(result));
    }

    @Operation(summary = "重试失败的转换任务（TXT 支持传入自定义分章正则）")
    @PostMapping("/{id}/retry")
    public ApiResponse<Void> retry(
            @PathVariable Long id,
            @RequestParam(required = false) String chapterRegex) {
        convertTaskService.retryTask(id, chapterRegex);
        return ApiResponse.ok();
    }
}
