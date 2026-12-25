package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.farm.vo.AdvancedAnalyticsSnapshot;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Aggregate-only, spreadsheet-safe export. No row identifiers, actors or clinical text. */
final class AdvancedAnalyticsCsv {
    private AdvancedAnalyticsCsv() {}

    static byte[] encode(AdvancedAnalyticsSnapshot a) {
        var out=new StringBuilder("\uFEFF");
        row(out,"统计区段","当地日","疾病分类","疾病","登记状态","指标","数值","单位","样本总数","已完成","耗时样本");
        row(out,"报表口径",null,null,null,null,"起始日期",a.from(),null,null,null,null);
        row(out,"报表口径",null,null,null,null,"截止日期",a.to(),null,null,null,null);
        row(out,"报表口径",null,null,null,null,"时区",a.timezone(),null,null,null,null);
        row(out,"报表口径",null,null,null,null,"统计时间",a.asOf(),null,null,null,null);
        row(out,"报表口径",null,null,null,null,"场舍范围",a.houseId()==null?"全场":"选定场舍",null,null,null,null);
        row(out,"报表口径",null,null,null,null,"栏位范围",a.penId()==null?"全部栏位":"选定栏位",null,null,null,null);
        for(var d:a.daily()) {
            String[] names={"去重异常上报","上报队列截至查询已接诊","当前关闭异常（按关闭日）","到期巡检","已完成巡检",
                "按时巡检","新开诊疗轮次","关闭诊疗轮次","到期防疫计划头次","已完成防疫计划头次"};
            long[] values={d.incidentReported(),d.incidentAccepted(),d.incidentClosed(),d.inspectionDue(),d.inspectionDone(),
                d.inspectionTimely(),d.roundOpened(),d.roundClosed(),d.preventionDue(),d.preventionCompleted()};
            for(int i=0;i<names.length;i++) row(out,"按日趋势",d.day(),null,null,null,names[i],values[i],
                  i>=8?"计划头次":i>=6?"轮":i>=3?"项":"条",null,null,null);
        }
        for(var d:a.diseases()) row(out,"疾病分布",null,d.category(),d.disease(),switch(d.classification()) {
            case "SUSPECTED" -> "疑似"; case "CONFIRMED" -> "专业确认"; case "WITHDRAWN" -> "已撤回";
            case "STALE_CONFIRMATION" -> "确认依据已变更"; default -> "未登记";
        },"所选期新开诊疗轮次",d.count(),"轮",null,null,null);
        for(var e:a.efficiency()) {
            String label=switch(e.metric()) {case "ACCEPTANCE"->"首次接诊";case "INCIDENT_CLOSURE"->"异常关闭";default->"诊疗轮次关闭";};
            row(out,"处置效率",null,null,null,null,label+"中位数",e.medianSeconds(),"秒",e.population(),e.completed(),e.durationSamples());
            row(out,"处置效率",null,null,null,null,label+"P90",e.p90Seconds(),"秒",e.population(),e.completed(),e.durationSamples());
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }
    private static void row(StringBuilder out,Object... cells) {
        for(int i=0;i<cells.length;i++) {
            if(i>0)out.append(',');
            String s=Objects.toString(cells[i],"");
            // Protect formula-looking directory labels, including whitespace-prefixed formulas.
            if(!s.isEmpty() && "=+-@".indexOf(s.stripLeading().isEmpty()?' ':s.stripLeading().charAt(0))>=0)
                s="'"+s;
            out.append('"').append(s.replace("\"","\"\"")).append('"');
        }
        out.append("\r\n");
    }
}
