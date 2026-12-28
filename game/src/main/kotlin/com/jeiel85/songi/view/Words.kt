package com.jeiel85.songi.view

import com.jeiel85.songi.core.Fruit
import com.jeiel85.songi.core.Gear
import com.jeiel85.songi.core.Goal
import com.jeiel85.songi.core.Tool
import com.jeiel85.songi.core.Watch

/** Names and what things do, in Korean. */
object Words {
    val fruit = listOf("블루베리", "체리", "라임", "귤", "레몬", "복숭아", "배", "멜론", "수박")
    fun name(f: Fruit) = fruit[f.ordinal]
    val guests = listOf("두더지", "고슴도치", "두꺼비", "거위", "염소", "수달", "멧돼지", "까치", "거북", "너구리", "토끼", "부엉이", "곰", "여우", "사슴", "청설모", "고양이", "족제비")
    fun name(t: Tool) = when (t) { Tool.BEES -> "벌통"; Tool.MAGNET -> "끌림"; Tool.HONEY -> "꿀단지"; Tool.BLAST -> "큰 과즙"; Tool.RIPE -> "햇볕"; Tool.PATIENCE -> "느긋함"; Tool.SEEDS -> "씨 뱉기"; Tool.RAINBOW -> "오색 열매"; Tool.TWIN -> "쌍둥이" }
    /** What it does at a level. */
    fun effect(t: Tool, l: Int) = when (t) {
        Tool.BEES -> "${7 - l / 2}발마다 벌이 ${1 + l}개 따 옴"
        Tool.MAGNET -> "같은 열매끼리 ${listOf("약하게", "세게", "아주 세게")[l - 1]} 끌림"
        Tool.HONEY -> "꿀이 ${listOf("더", "훨씬 더", "아주")[l - 1]} 자주 열림"
        Tool.BLAST -> "큰 열매가 ${20 * l}% 넓게 터짐"
        Tool.RIPE -> "딴 열매가 ${8 * l}%로 한 단계 큼"
        Tool.PATIENCE -> "덩굴이 ${l}발 늦게 내려옴"
        Tool.SEEDS -> "연쇄 5번이면 씨가 ${1 + l}개 땀"
        Tool.RAINBOW -> "${11 - 2 * l}발마다 오색 열매"
        Tool.TWIN -> "${34 * l}%로 하나 더 떨어짐"
    }
    fun picture(t: Tool) = "tool${t.ordinal}"
    fun name(g: Gear) = when (g) { Gear.SPYGLASS -> "망원경"; Gear.APRON -> "앞치마"; Gear.ALMANAC -> "농사 달력"; Gear.STRAP -> "새총 고무줄"; Gear.KEEPSAKE -> "단골 선물" }
    fun effect(g: Gear, l: Int) = when (g) { Gear.SPYGLASS -> "겨냥선이 ${l * 5}칸 더 보임"; Gear.APRON -> "흔들기 +$l"; Gear.ALMANAC -> "손님 ${l}명까지 덩굴이 천천히"; Gear.STRAP -> "큰 열매가 ${6 * l}% 넓게 터짐"; Gear.KEEPSAKE -> "도구 ${l}개를 가지고 시작" }
    fun goal(g: Goal) = when (g) {
        Goal.PICK_5, Goal.PICK_12, Goal.PICK_25 -> "한 발에 ${g.need}송이 떨어뜨리기"
        Goal.MERGE_30 -> "열매 ${g.need}번 합치기"
        Goal.GUESTS_2, Goal.GUESTS_4, Goal.GUESTS_8, Goal.GUESTS_12, Goal.GUESTS_18 -> "한 판에 손님 ${g.need}명 보내기"
        Goal.BANK_5 -> "벽에 튕겨 ${g.need}번 떨어뜨리기"; Goal.BANK_12 -> "한 판에 벽에 튕겨 ${g.need}번 떨어뜨리기"
        Goal.CHAIN_4, Goal.CHAIN_7, Goal.CHAIN_10, Goal.CHAIN_14 -> "${g.need}연쇄 내기"
        Goal.BIG_5 -> "큰 열매 ${g.need}번 쏘기"; Goal.BIG_20 -> "한 판에 큰 열매 ${g.need}번 쏘기"
        Goal.HONEY_40 -> "꿀 ${g.need}개 떨어뜨리기"; Goal.KNOT_150 -> "옹이 ${g.need}개 떨어뜨리기"
        Goal.PEAR_20 -> "배 ${g.need}개 만들기"; Goal.MELON_15 -> "멜론 ${g.need}개 만들기"; Goal.WATER_2 -> "수박 ${g.need}개 만들기"; Goal.BURST_1 -> "수박 둘을 합쳐 터뜨리기"
        Goal.QUICK_5 -> "${Watch.QUICK}발 안에 손님 보내기 ${g.need}번"
        Goal.BLAST_18, Goal.BLAST_35 -> "큰 열매 한 발에 ${g.need}송이"
        Goal.CALM_5 -> "흔들지 않고 손님 ${g.need}명 보내기"
        Goal.SCORE_60, Goal.SCORE_150 -> "한 판에 ${commas(g.need)}점"
        Goal.MET_18 -> "손님 ${g.need}명 모두 만나기"
    }
    fun picture(g: Gear) = when (g) { Gear.SPYGLASS -> "tool9"; Gear.APRON -> "tool10"; Gear.ALMANAC -> "tool11"; Gear.STRAP -> "bit5"; Gear.KEEPSAKE -> "tool2" }
}
