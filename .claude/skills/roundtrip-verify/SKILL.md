---
name: roundtrip-verify
description: 생성한 docx를 마크다운으로 역변환해 원고와 문제별로 비교한다. docx-build 실행 직후 항상, 정규화 규칙 변경 시 사용.
---

# roundtrip-verify

```bash
bash .claude/skills/roundtrip-verify/scripts/roundtrip.sh 원고.md 결과.docx output/docx/{실행ID}/verify.json
# 종료 코드: 0 전체 일치, 1 불일치 있음, 2 실행 오류
```

- 결과 docx에 정답 줄(Answer 스타일)이 있으면 정답지로 보고 정답까지 비교한다(앱은 학생용/정답지를 직접 알려 준다).

- 앱과 같은 Java 로직(`RoundtripVerifier`)을 CLI로 부른다. 스크립트에 비교 로직을 따로 두지 않는다.
- 원고와 결과를 `pandoc -t json`으로 AST로 읽어 문제별로 자른다. 결과 쪽은 `docx+styles`가 남긴 `custom-style`(ProblemNumber가 문제 시작, GroupStem이 묶음 지문)로 자른다.
- 글자 비교 대상: 원본 문제 본문·보기·공통 지문, 그리고 정답지에서는 정답(원고 `answer` 글자 ↔ 정답 줄에서 앞의 "정답"을 뗀 글자, 문제 끝에 붙여 비교). "정답 미입력" 줄은 뺀다.
- 비교에서 빼는 것: 번호(ProblemNumber, 정답지의 "변형" 표시 포함), `<보 기>` 제목(BogiTitle), 빠른 정답표(AnswerTable), 그림, 풀이 공간(빈 단락).
- 형식만 검사(설계서 v2 8장): 해설(Explanation 단락)·채점 기준(Rubric 표)은 원고에 `explanation`·`rubric`이 있으면 정답지 그 문제에 나와야 하고, 학생용에는 나오면 안 된다. 원고에 `difficulty`가 있으면 첫 문제 앞에 띠 그래프(Figure 그림)와 DifficultyTable 표가 있어야 한다(단위 이름 `난이도 정리`). 차이 문구는 `(해설)` → `(결과에 없음)`, `(나오면 안 됨)` → `(채점 기준)`처럼 나온다.
- 정규화(비교용만, `ComparisonNormalizer`): 공백·폭 없는 공백(U+200B) 제거, `\dfrac`→`\frac`, Word를 거친 `\left\{\begin{matrix}…\right.`→`cases`, `\left`/`\right` 제거, 글자 하나를 감싼 중괄호 제거, (10-31 사용자 승인) `\mathrm{X}`·`\mathrm X` → X, 수식 안 `~`·`\ ` → 공백(첨자가 붙은 `\mathrm{…}`은 중괄호를 남김), `\bigtriangleup` → `\triangle`, (11-01 사용자 승인) `\overset{⏜}` → `\overparen`, `\overset{\overleftrightarrow{}}` → `\overleftrightarrow`, `\stackrel` → `\overset`.
- 유형 연습지(5단계): 회차 제목(SectionTitle, 단위 "회차2 제목")·유형 이름(TypeLabel → 다음 문제의 구역 "유형 이름")은 위치만 검사한다. 회차 제목 뒤 문제 키는 "회차2/3", 묶음은 "묶음@회차2/2".
- 수식 개수도 문제별로 같아야 일치다.
- 출력 `verify.json`: 문제별 `key`(번호, `묶음@첫번호`, `난이도 정리`), `matched`, `expectedMath`/`actualMath`, `differences`(앞 글자 `before`, 원고 `expected`, 결과 `actual`).
- **불일치를 정규화 규칙을 넓혀 덮지 않는다.** 규칙 추가는 사용자 확인 후 설계서 8장 목록과 `ComparisonNormalizer`에 함께 적는다.
