package com.influencer.content.api.web;

import com.influencer.content.core.application.port.in.ManageCampaignAttributionUseCase;
import com.influencer.content.core.domain.exception.BadRequestException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@RestController
public class CampaignAttributionController {
    private static final long MAX_CSV_BYTES=5L*1024*1024;
    private final ManageCampaignAttributionUseCase useCase;
    public CampaignAttributionController(ManageCampaignAttributionUseCase useCase){this.useCase=useCase;}

    @PostMapping(value="/api/v1/campaigns/{campaignId}/orders/import",consumes="multipart/form-data")
    @PreAuthorize("hasRole('BUSINESS')")
    public ManageCampaignAttributionUseCase.ImportBatchResult importCsv(@PathVariable UUID campaignId,
            @RequestPart("file") MultipartFile file,@AuthenticationPrincipal Jwt jwt) throws Exception {
        if(file.getSize()>MAX_CSV_BYTES)throw new BadRequestException("CSV tối đa 5 MB");
        String text=new String(file.getBytes(), StandardCharsets.UTF_8);
        if(text.startsWith("\uFEFF"))text=text.substring(1);
        String[] lines=text.split("\\R",-1); if(lines.length==0)throw new BadRequestException("CSV rỗng");
        if(!List.of("order_ref","coupon_code","amount","ordered_at").equals(parseLine(lines[0])))
            throw new BadRequestException("CSV bắt buộc header order_ref,coupon_code,amount,ordered_at");
        int end=lines.length;while(end>1&&lines[end-1].isBlank())end--;
        if(end-1>10_000)throw new BadRequestException("CSV tối đa 10.000 dòng");
        List<ManageCampaignAttributionUseCase.OrderInput> inputs=new ArrayList<>();
        for(int i=1;i<end;i++){List<String> c=parseLine(lines[i]);
            if(c.size()!=4){inputs.add(new ManageCampaignAttributionUseCase.OrderInput("",null,null,null));continue;}
            BigDecimal amount=null;Instant ordered=null;try{amount=new BigDecimal(c.get(2).trim());}catch(Exception ignored){}
            try{ordered=Instant.parse(c.get(3).trim());}catch(Exception ignored){}
            inputs.add(new ManageCampaignAttributionUseCase.OrderInput(c.get(0),c.get(1),amount,ordered));}
        return useCase.importOrders(CallerBusinessId.of(jwt),campaignId,inputs,"CSV");
    }

    @PostMapping("/api/v1/business/webhook-secret/rotate")
    @PreAuthorize("hasRole('BUSINESS')") @ResponseStatus(HttpStatus.CREATED)
    public ManageCampaignAttributionUseCase.WebhookSecretResult rotate(@AuthenticationPrincipal Jwt jwt){return useCase.rotateWebhookSecret(CallerBusinessId.of(jwt));}

    public record CostRequest(@NotNull BigDecimal kocPaymentCost,@NotNull BigDecimal sampleCost){}
    @PutMapping("/api/v1/campaigns/{campaignId}/kocs/{kocId}/cost")
    @PreAuthorize("hasRole('BUSINESS')")
    public ManageCampaignAttributionUseCase.CostResult cost(@PathVariable UUID campaignId,@PathVariable UUID kocId,
            @Valid @RequestBody CostRequest request,@AuthenticationPrincipal Jwt jwt){
        return useCase.upsertCost(CallerBusinessId.of(jwt),campaignId,kocId,request.kocPaymentCost(),request.sampleCost());}

    @GetMapping("/api/v1/campaigns/{campaignId}/roi")
    @PreAuthorize("hasAnyRole('BUSINESS','ADMIN')")
    public ManageCampaignAttributionUseCase.CampaignRoi report(@PathVariable UUID campaignId,@AuthenticationPrincipal Jwt jwt){return useCase.report(CallerBusinessId.of(jwt),campaignId);}

    private static List<String> parseLine(String line){List<String> out=new ArrayList<>();StringBuilder b=new StringBuilder();boolean quoted=false;
        for(int i=0;i<line.length();i++){char ch=line.charAt(i);if(ch=='"'){if(quoted&&i+1<line.length()&&line.charAt(i+1)=='"'){b.append('"');i++;}else quoted=!quoted;}else if(ch==','&&!quoted){out.add(b.toString());b.setLength(0);}else b.append(ch);}out.add(b.toString());return out;}
}
