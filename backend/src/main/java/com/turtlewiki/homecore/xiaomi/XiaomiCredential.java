package com.turtlewiki.homecore.xiaomi;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 米家账号同步 / 导入得到的设备 token 库，按 did 关联。
 * 局域网发现到设备后，用 did 匹配这里并自动添加/更新设备 IP。
 */
@Data
@TableName("xiaomi_credential")
public class XiaomiCredential {

    @TableId(type = IdType.INPUT)
    private String did;

    private String name;
    private String model;
    private String mac;
    private String tokenCipher;
    private String lastIp;

    @TableField(fill = FieldFill.INSERT)
    private Long createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedAt;
}
