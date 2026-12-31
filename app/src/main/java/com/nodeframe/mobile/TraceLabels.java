package com.nodeframe.mobile;

import java.util.List;

/** Static operator identifiers only. Never use user-editable node, effect or project names. */
final class TraceLabels {
    private TraceLabels(){}
    static String graph(TopProgram program) {
        TopProgram.Operation op=program.root;
        while (op!=null && (op.step.type==GraphDocument.Type.OUTPUT || op.step.type==GraphDocument.Type.NULL)
                && !op.inputs.isEmpty()) op=op.inputs.get(0);
        return op==null ? "graph" : op.step.type.name();
    }
    static String batch(String type,List<?> items) {
        if(items==null)return type;
        StringBuilder out=new StringBuilder(type).append('[');
        for(Object item:items){
            if(out.length()>92){out.append('~');break;}
            GraphDocument.Step step=item instanceof GraphDocument.Step
                    ?(GraphDocument.Step)item:((TopProgram.Operation)item).step;
            if(out.charAt(out.length()-1)!='[')out.append(',');
            out.append(step.type.name());
        }
        return out.append(']').toString();
    }
}
