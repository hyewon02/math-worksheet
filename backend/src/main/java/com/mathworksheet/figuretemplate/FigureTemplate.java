package com.mathworksheet.figuretemplate;

import java.util.Set;

/** 그림 틀 하나. 파라미터를 검사하고 {@link Sketch}에 그린다 */
interface FigureTemplate {

    String name();

    /** LLM에게 보여 주는 한국어 설명 */
    String description();

    /** 파라미터 JSON 스키마(칸마다 한국어 description, 범위는 minimum/maximum) */
    String schema();

    /** 쓸 수 있는 최상위 칸 이름 */
    Set<String> fields();

    Sketch draw(Params p);
}
