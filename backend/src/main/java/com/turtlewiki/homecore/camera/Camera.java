package com.turtlewiki.homecore.camera;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("camera")
public class Camera {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long roomId;
    private String name;
    private String protocol;
    private String host;
    private Integer port;
    private String path;
    private String usernameCipher;
    private String passwordCipher;
    private Integer enabled;
    private String status;
    private Long lastCheckedAt;
    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private Long createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedAt;
}
