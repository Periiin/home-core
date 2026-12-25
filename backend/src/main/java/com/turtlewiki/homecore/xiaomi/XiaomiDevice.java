package com.turtlewiki.homecore.xiaomi;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("xiaomi_device")
public class XiaomiDevice {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long roomId;
    private String name;
    private String model;
    private String host;
    private String tokenCipher;
    private String did;
    private String firmware;
    private String hardware;
    private Integer enabled;
    private Integer pollIntervalSeconds;
    private Integer online;
    private Long lastSeenAt;
    private Long lastPollAt;
    private String lastError;
    private String specModel;
    private String specJson;
    private String stateJson;
    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private Long createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedAt;
}
