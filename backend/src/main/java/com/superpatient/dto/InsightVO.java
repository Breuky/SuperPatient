package com.superpatient.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 报告解读结果。免责声明由服务端拼接，不交给模型生成 */
@Data
public class InsightVO {

    /** simple / agent / rule（模型不可用时的降级） */
    private String mode;
    private String summary;
    /** 按工具实际读取的记录编号和日期生成，不使用模型编造的链接。 */
    private Map<Long, String> sources = new java.util.LinkedHashMap<>();
    private List<Highlight> highlights = new ArrayList<>();
    private List<String> warnings = new ArrayList<>();
    /** 用户问的是病因/危害/要不要治疗这类医学判断，系统只给数据、不给结论 */
    private boolean outOfScope;
    /** 越界时说明「我能提供什么」 */
    private String scopeNote;
    /** 问题与检查数据完全无关（天气、写诗、编程…） */
    private boolean offTopic;
    /**
     * 规则层给出的能力上限：L0 数据查询 / L1 数据解释 / L2 医学判断 / L3 服务代办。
     * 模型只能在此上限内作答，前端据此切换展示形态（免责、拒答、服务入口）。
     */
    private String capability;
    /**
     * 导诊结果（仅 L3 且本次调用了 suggest_departments）：
     * { based_on: [...], departments: [{name, score, reasons}], unmapped: [...], note }
     */
    private Map<String, Object> triage;
    /** 白名单医院候选（仅本次调用了 find_hospitals）：{ hospitals: [...], note } */
    private Map<String, Object> hospitals;
    /** 知识条目检索结果（仅本次调用了 search_knowledge）：{ hits: [...], note } */
    private Map<String, Object> knowledge;
    /** 无关时可点的示例问题 */
    private List<String> suggestions = new ArrayList<>();
    /** agent 模式下了几轮 */
    private Integer turns;
    /** 每次工具调用的轨迹，agent 模式才有 */
    private List<TraceItem> trace = new ArrayList<>();
    private boolean degraded;
    private String disclaimer;
    /** 模型 token 用量，仅用于对照实验 */
    private Map<String, Object> usage;

    @Data
    public static class Highlight {
        private String indicator;
        private String text;
        private String basis;
    }

    @Data
    public static class TraceItem {
        private String tool;
        private Map<String, Object> args;
        private Integer ms;
        private Boolean ok;
    }
}