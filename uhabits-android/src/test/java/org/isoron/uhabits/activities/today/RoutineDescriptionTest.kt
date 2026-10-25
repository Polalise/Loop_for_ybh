/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.activities.today

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineDescriptionTest {
    @Test fun restUsesOnlyExplicitTableAndMostSpecificExerciseMatch() {
        val source = "상체\n\n1. 밴드 보조 풀업 — 3세트 × 5회\n2. 체스트 서포티드 덤벨 로우 — 3세트 × 10회\n3. 새 운동 — 2세트 × 5회\n\n4. 휴식\n\n| 운동 종류 | 권장 휴식 |\n|---|---|\n| 풀업, 로우 | 2~3분 |\n| 덤벨 로우 등 | 약 90~120초 |"
        val result = RoutineDescription.parse(source)
        assertEquals("2~3분", result.exercises[0].rest)
        // Both rows refer to 로우 after normalization; equally specific matches keep source order.
        assertEquals("2~3분", result.exercises[1].rest)
        assertNull(result.exercises[2].rest)
        val exact = RoutineDescription.parse(source.replace("덤벨 로우 등", "체스트 서포티드 덤벨 로우"))
        assertEquals("약 90~120초", exact.exercises[1].rest)
    }
    @Test fun checklistStateRemainsDistinctAndGuidanceKeepsEverySentence() {
        assertEquals("완료: 준비 운동", RoutineDescription.readableLine("- [x] 준비 운동"))
        assertEquals("완료: 물 마시기", RoutineDescription.readableLine("- [X] 물 마시기"))
        assertEquals("미완료: 정리 운동", RoutineDescription.readableLine("- [ ] 정리 운동"))
        val source = "가슴을 지지한다. 무게는 2.5kg으로 시작한다. 통증이 있으면 중단한다."
        assertEquals(3, RoutineDescription.guidanceParagraphs(source).size)
        assertEquals(source, RoutineDescription.guidanceParagraphs(source).joinToString(" "))
    }
    @Test fun customDescriptionKeepsAllTextWithoutWorkoutAssumptions() {
        val source = "식후 걷기\n\n1. 편한 신발\n2. 천천히 걷기\n\n메모: 무리하지 않기"
        val result = RoutineDescription.parse(source)
        assertEquals(source, result.introduction)
        assertEquals(emptyList<RoutineDescription.Exercise>(), result.exercises)
    }

    @Test fun workoutKeepsAllSectionsAndMatchesGuidanceWithDumbbellPrefix() {
        val source = "화요일 · 하체 A\n주 4일\n\n1. 덤벨 고블릿 스쿼트 — 3세트 × 10~15회\n2. 새 운동 — 2세트 × 5회\n\n3. 운동 수행 방법과 주의사항\n\n하체 운동\n- 고블릿 스쿼트: 발바닥 전체로 누른다.\n- 다른 운동: 참고 내용\n\n4. 휴식\n\n| 운동 | 휴식 |\n|---|---|\n| 스쿼트 | 2~3분 |\n\n6. 간단한 운동 기록 양식\n\n운동명:\n통증·특이사항:"
        val result = RoutineDescription.parse(source)
        assertEquals(2, result.exercises.size)
        assertEquals("발바닥 전체로 누른다.", result.exercises[0].guidance)
        assertNull(result.exercises[1].guidance)
        assertEquals(3, result.sections.size)
        assertEquals("하체 운동\n- 고블릿 스쿼트: 발바닥 전체로 누른다.\n- 다른 운동: 참고 내용", result.sections[0].body)
        assertEquals("운동명:\n통증·특이사항:", result.sections.last().body)
    }
}
