package com.linyi.pighealth.system.service;

import static com.linyi.pighealth.system.exception.ApiError.*;
import com.linyi.pighealth.system.dto.IdentityRequests.WechatConsent;
import com.linyi.pighealth.system.integration.*;
import com.linyi.pighealth.system.mapper.WechatIdentityMapper;
import com.linyi.pighealth.system.security.Access;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WechatReminders {
    private final WechatIdentityMapper mapper;
    private final WechatGateway gateway;
    private final WechatSender sender;
    private final Access access;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public WechatReminders(WechatIdentityMapper mapper,WechatGateway gateway,WechatSender sender,Access access,
            @Value("${PIGHEALTH_WECHAT_ONCE_KEY:}") String secret) {
        this.mapper=mapper; this.gateway=gateway; this.sender=sender; this.access=access;
        byte[] bytes;
        try { bytes=Base64.getDecoder().decode(secret); }
        catch (IllegalArgumentException ignored) { bytes=new byte[0]; }
        key=bytes.length==32 ? new SecretKeySpec(bytes,"AES") : null;
    }

    private String protect(UUID binding,String text,boolean seal) throws GeneralSecurityException {
        var cipher=Cipher.getInstance("AES/GCM/NoPadding");
        var iv=new byte[12];
        byte[] data;
        if (seal) {
            random.nextBytes(iv);
            data=text.getBytes(StandardCharsets.UTF_8);
        } else {
            byte[] bytes=Base64.getDecoder().decode(text);
            System.arraycopy(bytes,0,iv,0,iv.length);
            data=Arrays.copyOfRange(bytes,iv.length,bytes.length);
        }
        cipher.init(seal?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));
        cipher.updateAAD(binding.toString().getBytes(StandardCharsets.UTF_8));
        byte[] out=cipher.doFinal(data);
        if (!seal) return new String(out,StandardCharsets.UTF_8);
        return Base64.getEncoder().encodeToString(java.nio.ByteBuffer.allocate(iv.length+out.length).put(iv).put(out).array());
    }

    @Transactional
    public void authorize(UUID farm,WechatConsent request) {
        var user=access.farm(farm,true).user();
        require(key!=null && sender.enabled(),503,"WECHAT_NOT_CONFIGURED");
        require(sender.template().equals(request.templateId()),422,"INVALID_REQUEST");
        var recipient=gateway.recipient(request.code());
        UUID binding=mapper.binding(user.sessionId(),user.id(),farm,user.contextVersion(),
                recipient.subject().appId(),recipient.subject().digest());
        require(binding!=null && sender.app().equals(recipient.subject().appId()),403,"ACTION_FORBIDDEN");
        try {
            mapper.authorize(binding,user.sessionId(),farm,user.contextVersion(),sender.template(),
                    protect(binding,recipient.openId(),true));
            access.audit(user,farm,"WECHAT_TODO_CONSENT",binding,null);
        } catch (GeneralSecurityException e) {
            throw new com.linyi.pighealth.system.exception.ApiError(503,"WECHAT_UNAVAILABLE");
        }
    }

    @Scheduled(fixedDelayString="${pighealth.wechat.interval-ms:30000}")
    public void dispatch() {
        mapper.invalidate();
        if (key==null || !sender.enabled()) return;
        // Single-statement reservation commits before any network I/O. Never replay uncertain deliveries.
        for (int i=0;i<10;i++) {
            var item=mapper.take(sender.template(),sender.app());
            if (item==null) break;
            String outcome;
            try {
                outcome=sender.send(protect(item.binding(),item.envelope(),false));
            } catch (GeneralSecurityException | IllegalArgumentException | IndexOutOfBoundsException ignored) {
                outcome="REJECTED";
            }
            mapper.finish(item.notification(),outcome);
        }
    }
}
