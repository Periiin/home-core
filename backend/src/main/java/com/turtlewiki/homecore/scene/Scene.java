package com.turtlewiki.homecore.scene;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("scene")
public class Scene {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;
    private String icon;
    private String description;
    private String actions;
    private Integer enabled;
    private Long lastRunAt;

    @TableField(fill = FieldFill.INSERT)
    private Long createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedAt;
}
