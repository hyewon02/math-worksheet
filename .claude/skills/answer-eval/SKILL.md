---
name: answer-eval
description: 나눈 문제와 정답지 답을 "구역 + 쪽 범위 + 번호"로 짝짓고 최종 답을 규칙으로 뽑은 뒤, 라벨이 있으면 정답 정확도(찾음·뽑음·맞음·틀림)를 계산한다. v2 1단계, 정답 매칭·최종 답 추출 규칙 변경 후 사용. Mathpix를 부르지 않는다.
---

# answer-eval

```bash
bash .claude/skills/answer-eval/scripts/answer_eval.sh <문제 PDF> <문제 쪽> <정답 PDF> <정답 쪽> <출력 폴더> [라벨.json] [구역설정.json]
# 결과: answers.md, answers.json, (라벨 있으면) answer-eval.md·json   종료 코드: 0 전부 맞음, 1 못 찾음·틀림 있음, 2 오류
```

- 앱과 같은 Java 코드(`com.mathworksheet.pdf.answer.*`)를 `./gradlew pdfTool answers`로 부른다(설계서 5장 A-6).
- 정답지 머리: 이름 + 교과서 쪽 범위("190쪽~196쪽", "168~171쪽", "P. 200"). 같은 머리에서 번호가 다시 1부터 시작하면 다른 묶음(예: O, X 답)이다.
- 번호–답 붙음("0220", "문제 59 cm", "\(245°…")은 다음에 올 번호로 시작하고 같은 자리 글자 층이 띄어 쓴 것을 보고만 나눈다. 확인 못 하면 확인 필요.
- 최종 답은 원문의 연속된 일부만 뽑는다(SHORT, SUB_EQUATION, SENTENCE, CHOICE, EQUATION). 괄호가 맞지 않는 조각은 버린다. 못 뽑은 것은 2단계에서 AI 원문 인용으로.
- 라벨은 pdf-split-eval과 같은 파일(`samples/labels-pdf/*.json`)의 `answer` 칸. **틀림(뽑았는데 다름)**이 가장 위험한 수치다. 라벨을 결과에 맞춰 바꾸지 않는다.
