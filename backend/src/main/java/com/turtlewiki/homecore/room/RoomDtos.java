package com.turtlewiki.homecore.room;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class RoomDtos {

    private RoomDtos() {
    }

    public record Request(
            @NotBlank(message = "房间名称不能为空")
            @Size(max = 32, message = "房间名称最长 32 位")
            String name,
            @Size(max = 32, message = "图标最长 32 位")
            String icon,
            Integer sortOrder,
            @Size(max = 128, message = "备注最长 128 位")
            String remark) {
    }

    public record Response(
            Long id,
            String name,
            String icon,
            Integer sortOrder,
            String remark,
            Long createdAt) {

        public static Response from(Room room) {
            return new Response(room.getId(), room.getName(), room.getIcon(),
                    room.getSortOrder(), room.getRemark(), room.getCreatedAt());
        }
    }
}
