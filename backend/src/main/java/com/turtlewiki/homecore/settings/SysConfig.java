package com.turtlewiki.homecore.settings;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sys_config")
public class SysConfig {

    @TableId(value = "key", type = IdType.INPUT)
    private String key;

    private String value;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedAt;
}
