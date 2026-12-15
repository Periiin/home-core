package com.turtlewiki.homecore.room;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.turtlewiki.homecore.common.ApiResult;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    private final RoomService roomService;

    @GetMapping
    public ApiResult<List<RoomDtos.Response>> list() {
        return ApiResult.ok(roomService.list());
    }

    @PostMapping
    @SaCheckRole("ADMIN")
    public ApiResult<RoomDtos.Response> create(@Valid @RequestBody RoomDtos.Request request) {
        return ApiResult.ok(roomService.create(request));
    }

    @PutMapping("/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<RoomDtos.Response> update(@PathVariable Long id,
                                               @Valid @RequestBody RoomDtos.Request request) {
        return ApiResult.ok(roomService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<Void> delete(@PathVariable Long id) {
        roomService.delete(id);
        return ApiResult.ok();
    }
}
