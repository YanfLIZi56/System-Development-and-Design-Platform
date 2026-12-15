package com.sddp.engine.model;

import java.util.ArrayList;
import java.util.List;

/**
 * AI / 规则引擎产出的一次设计草案。刻意与持久化实体解耦：
 * 草案只是"候选"，经人工确认后才落库为正式设计。
 */
public class DesignDraft {
    public List<Req> requirements = new ArrayList<>();
    public List<Ctx> contexts = new ArrayList<>();
    public List<Agg> aggregates = new ArrayList<>();
    public List<Uc> useCases = new ArrayList<>();
    public List<String> assumptions = new ArrayList<>();
    public List<String> risks = new ArrayList<>();
    public List<String> conflicts = new ArrayList<>();

    public static class Req {
        public String code;
        public String title;
        public String detail;
        public String module;
        public String source = "PRD";
        public String evidence;
        public double confidence = 0.8;

        public Req() {
        }

        public Req(String code, String title, String detail, String module) {
            this.code = code;
            this.title = title;
            this.detail = detail;
            this.module = module;
        }
    }

    public static class Ctx {
        public String name;
        public String description;
        public String type = "SUPPORTING";
        public String track = "FULL_DDD";
        public String actors;
        public String evidence;
    }

    public static class Agg {
        public String name;
        public String contextName;
        public String kind = "AGGREGATE";
        public String description;
        public List<String> fields = new ArrayList<>();
        public List<String> invariants = new ArrayList<>();
        public int ret = 1;
        public boolean external = false;
        public String evidence;
        public double confidence = 0.8;
    }

    public static class Uc {
        public String name;
        public String aggregateName;
        public String action = "CREATE";
        public String description;
        public String actors;
        public List<String> elements = new ArrayList<>();
        public List<String> refs = new ArrayList<>();
        public String evidence;
        public double confidence = 0.8;
    }
}
