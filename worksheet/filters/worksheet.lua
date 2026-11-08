--[[
문제지 Lua 필터 (설계서 8장 "문제지 생성 순서" 3, docs/manuscript-format.md "Lua 필터가 하는 일")

입력: 원고 마크다운(difficulty / section / problem / typelabel / choices / choices.image / bogi / answer / explanation /
      rubric / group 구역). section(회차 제목)·typelabel(유형 이름)은 v2 5단계 유형 연습지용.
출력: 형식 파일의 필수 스타일(custom-style)을 입힌 블록

지키는 것
  - 본문 글자(Str, Math, Image, Table 내용)는 바꾸지 않는다.
    붙이는 것은 번호, Word 탭, <보 기> 제목, 정답 줄, 정답표, 빈 공간, 정답지의 "변형"·"해설"·표 머리 글자뿐이다.
  - 학생용에서는 explanation·rubric 구역을 지운다. difficulty(띠 그래프·난이도 표)는 학생용·정답지 모두 넣는다.
  - section → SectionTitle 단락(둘째 회차부터 앞에 쪽 나눔), typelabel → 번호 줄 위 TypeLabel 단락. 학생용·정답지 모두.
    정답지의 빠른 정답표는 회차마다 따로(회차 제목 Answer 단락 + 표).
  - 줄을 나누는 위치의 SoftBreak(원고의 줄바꿈)는 단락 경계나 Word 탭으로 바뀐다(공백 문자만 영향).
  - 본문·공통 지문의 줄바꿈은 항목·문장 끝·자료 목록이면 Word 줄바꿈으로, 그림만 있는 줄은 Figure 단락으로 나눈다(body_parts). 글자는 그대로다.

정답지: pandoc ... -M answers=true
]]

-- 형식 파일(build_template.py)과 맞춘 치수
local TWIP_PER_CM = 567
-- 표 너비 = 본문 너비 × 44%(설계서 9장, A4 2단에서 약 7.7cm로 한 단 안에 들어감).
-- Pandoc은 열 너비를 비율로만 쓰고(tblW type=pct), Word는 그 비율을 "본문"이 아니라
-- "단" 너비에 곱한다(미리보기로 확인: 44%를 그대로 넣으면 8.2cm × 44% = 3.6cm).
-- 그래서 본문 44%에 해당하는 값을 단 기준 비율로 바꿔 넣는다.
local BODY_TWIP, COLUMN_TWIP = 9866, 4649   -- build_template.py의 BODY_W, COL_W
local TABLE_RATIO = 0.44 * BODY_TWIP / COLUMN_TWIP   -- ≈ 0.934 (단 기준)
-- 가장 긴 보기 너비(칸) 기준. 형식마다 단 너비·글자 크기가 달라 형식 설정에서 -M choices5-max=5 -M choices3-max=10으로 넘긴다.
-- 넘기지 않으면 설계서 8장 기본값(9/15)을 쓴다.
local CHOICES5_MAX = 9
local CHOICES3_MAX = 15

local ANSWERS = false
local answer_rows = {}            -- 정답표: { num=, inlines=, source=, section= }
local sections = {}               -- 유형 연습지 회차 제목(인라인 목록). answer_rows의 section은 이 목록의 번호(앞이면 0)

local TAB = function() return pandoc.RawInline('openxml', '<w:r><w:tab/></w:r>') end

local function styled_div(style, blocks)
  return pandoc.Div(blocks, pandoc.Attr('', {}, { { 'custom-style', style } }))
end

local function styled_span(style, inlines)
  return pandoc.Span(inlines, pandoc.Attr('', {}, { { 'custom-style', style } }))
end

local function is_blank(el)
  return el.t == 'Space' or el.t == 'SoftBreak' or el.t == 'LineBreak'
end

local function cell(inlines) return { pandoc.Plain(inlines) } end

local function trim(inlines)
  local out = pandoc.List(inlines)
  while #out > 0 and is_blank(out[1]) do out:remove(1) end
  while #out > 0 and is_blank(out[#out]) do out:remove(#out) end
  return out
end

------------------------------------------------------------------------
-- 보기 너비 계산
------------------------------------------------------------------------
local function char_width(cp)
  if (cp >= 0x1100 and cp <= 0x11FF) or (cp >= 0x3130 and cp <= 0x318F)
      or (cp >= 0xAC00 and cp <= 0xD7A3) or (cp >= 0x4E00 and cp <= 0x9FFF) then
    return 2
  end
  return 1
end

local function text_width(s)
  local w = 0
  for _, cp in utf8.codes(s) do w = w + char_width(cp) end
  return w
end

-- 수식 너비(칸 = 본문 글자 크기의 반각 하나, 10pt에서 약 0.18cm). Word가 그린 수식을 PDF에서 잰 값(10-31)으로 맞췄다.
--   숫자·문자 1.1, 이항 연산(+ − × ÷ ±, 양쪽 간격 포함) 2.35, 부호(맨 앞·여는 괄호 뒤 −) 1.5, 관계(= < ≤ …) 2.6,
--   괄호 0.85, 위·아래 첨자 0.8배, 글 속 분수 = 분자·분모 중 넓은 쪽 × 0.75 + 0.6, 제곱근 = 안 + 1.35.
-- 예전에는 명령어(\times 등)를 0칸으로 세어 "2^{2}\times3\times5"가 4칸(실제 8.9칸)이 되었고,
-- 한 줄 5개 칸에서 넘쳐 보기 번호와 수식이 줄 끝에서 갈라졌다. Word는 글자와 수식 사이에서 항상 줄을 바꿀 수 있어
-- (줄바꿈 없는 공백도 소용없음, 10-31 실측) 보기가 갈라지지 않게 하는 방법은 넓이를 제대로 재서 한 줄 개수를 줄이는 것뿐이다.
local function set_of(list)
  local t = {}
  for _, k in ipairs(list) do t[k] = true end
  return t
end
local MATH_CHAR, BIN_W, UNARY_W, REL_W, PAREN_W, SCRIPT = 1.1, 2.35, 1.5, 2.6, 0.85, 0.8
local BIN_CMDS = set_of({ 'times', 'div', 'pm', 'mp', 'cdot', 'cup', 'cap', 'setminus', 'oplus', 'ast' })
local REL_CMDS = set_of({ 'le', 'ge', 'leq', 'geq', 'ne', 'neq', 'approx', 'equiv', 'sim', 'simeq', 'cong',
  'parallel', 'perp', 'in', 'notin', 'subset', 'subseteq', 'supset', 'supseteq', 'propto', 'to', 'rightarrow',
  'leftarrow', 'Rightarrow', 'Leftarrow', 'Leftrightarrow', 'leftrightarrow', 'mapsto', 'lt', 'gt', 'leqq', 'geqq' })
local ZERO_CMDS = set_of({ 'left', 'right', 'displaystyle', 'textstyle', 'scriptstyle', 'big', 'Big', 'bigg', 'Bigg',
  'bigl', 'bigr', 'Bigl', 'Bigr', 'limits', 'nolimits', 'begin', 'end', 'hline', 'nonumber' })
local ARG_CMDS = set_of({ 'text', 'textrm', 'mbox', 'mathrm', 'operatorname', 'mathbf', 'mathit', 'textbf', 'mathsf',
  'boldsymbol', 'mathbb', 'mathcal', 'overline', 'underline', 'overrightarrow', 'overleftarrow', 'overleftrightarrow',
  'vec', 'hat', 'bar', 'widehat', 'tilde', 'widetilde', 'dot', 'ddot', 'overparen', 'overarc', 'mathring' })
local WIDE_CMDS = { quad = 2, qquad = 4, cdots = 3, ldots = 3, dots = 3, triangle = 1.9, angle = 1.3, circ = 0.75,
  prime = 0.4, infty = 1.6, therefore = 1.3, because = 1.3 }

local tex_parse   -- 앞에서 선언(서로 부른다)

-- 다음 덩어리 하나({…} 묶음, 명령어 하나, 글자 하나)의 너비. 반환: 너비, 다음 위치
local function tex_atom(s, i)
  while i <= #s and s:sub(i, i):match('%s') do i = i + 1 end
  if i > #s then return 0, i end
  local c = s:sub(i, i)
  if c == '{' then return tex_parse(s, i + 1, '}') end
  if c == '\\' then
    local w, j = tex_parse(s, i, nil, true)
    return w, j
  end
  local cp = utf8.codepoint(s, i)
  return (char_width(cp) == 2 and 2.0 or MATH_CHAR), i + #utf8.char(cp)
end

-- s의 i부터 closing(없으면 끝)까지 너비. once면 덩어리(명령어) 하나만 읽는다. 반환: 너비, 다음 위치
tex_parse = function(s, i, closing, once)
  local w = 0
  local operand = false     -- 바로 앞이 수·문자·닫는 괄호면 + −는 이항 연산
  local n = #s
  while i <= n do
    local c = s:sub(i, i)
    if closing and c == closing then return w, i + 1 end
    if c == '{' then
      local gw; gw, i = tex_parse(s, i + 1, '}'); w = w + gw; operand = true
    elseif c == '}' then
      i = i + 1
    elseif c == '^' or c == '_' then
      local aw; aw, i = tex_atom(s, i + 1); w = w + aw * SCRIPT
    elseif c == '\\' then
      local name = s:match('^[A-Za-z]+', i + 1)
      if not name then
        local ch = s:sub(i + 1, i + 1)
        if ch == '{' or ch == '}' or ch == '|' then w = w + PAREN_W; operand = (ch == '}')
        elseif ch == ',' then w = w + 0.3
        elseif ch == ';' or ch == ' ' then w = w + 0.5
        elseif ch == ':' then w = w + 0.4
        elseif ch == '%' or ch == '#' or ch == '$' or ch == '&' then w = w + MATH_CHAR; operand = true end
        i = i + 2
      else
        i = i + 1 + #name
        if name == 'frac' or name == 'dfrac' or name == 'tfrac' or name == 'cfrac' then
          local a, b
          a, i = tex_atom(s, i); b, i = tex_atom(s, i)
          w = w + math.max(a, b) * 0.75 + 0.6; operand = true
        elseif name == 'sqrt' then
          local j = i
          while j <= n and s:sub(j, j):match('%s') do j = j + 1 end
          if s:sub(j, j) == '[' then
            local k = s:find(']', j, true) or n
            w = w + text_width(s:sub(j + 1, k - 1)) * 0.6; i = k + 1
          end
          local a; a, i = tex_atom(s, i); w = w + a + 1.35; operand = true
        elseif name == 'begin' or name == 'end' then
          local k = s:match('^%s*%b{}()', i); if k then i = k end
        elseif name == 'left' or name == 'right' then
          if s:sub(i, i) == '.' then i = i + 1 end
          operand = (name == 'right')
        elseif ZERO_CMDS[name] then
          -- 크기·모양만 바꾸는 명령
        elseif ARG_CMDS[name] then
          local a; a, i = tex_atom(s, i); w = w + a * 1.05; operand = true
        elseif BIN_CMDS[name] then
          w = w + (operand and BIN_W or UNARY_W); operand = false
        elseif REL_CMDS[name] then
          w = w + REL_W; operand = false
        else
          w = w + (WIDE_CMDS[name] or 1.2); operand = true    -- 그리스 문자 등 기호 하나
        end
      end
    elseif c:match('%s') or c == '&' then
      i = i + 1
    elseif c == '+' or c == '-' or c == '*' then
      w = w + (operand and BIN_W or UNARY_W); operand = false; i = i + 1
    elseif c == '=' or c == '<' or c == '>' then
      w = w + REL_W; operand = false; i = i + 1
    elseif c == '(' or c == '[' then
      w = w + PAREN_W; operand = false; i = i + 1
    elseif c == ')' or c == ']' or c == '|' then
      w = w + PAREN_W; operand = true; i = i + 1
    elseif c == ',' or c == ';' or c == ':' then
      w = w + 0.9; operand = false; i = i + 1
    elseif c == '.' then
      w = w + 0.45; i = i + 1
    elseif c == '~' then
      w = w + 0.5; i = i + 1
    elseif c == "'" or c == '!' then
      w = w + 0.5; operand = true; i = i + 1
    else
      local cp = utf8.codepoint(s, i)
      w = w + (char_width(cp) == 2 and 2.0 or MATH_CHAR); operand = true; i = i + #utf8.char(cp)
    end
    if once then return w, i end
  end
  return w, i
end

local function tex_width(s)
  local ok, w = pcall(function() return (tex_parse(s, 1, nil)) end)
  if ok then return w * 1.03 end   -- 실측보다 조금 작게 나온 식(아래 첨자·로만체)을 위한 여유 3%
  return text_width(s)     -- 읽지 못하는 LaTeX: 글자 수로(넉넉하게)
end

local function is_circled(cp) return cp >= 0x2460 and cp <= 0x2473 end

local function first_cp(s)
  for _, cp in utf8.codes(s) do return cp end
end

-- 보기 한 개(①~⑤ 표시 포함 인라인 목록)의 너비. 맨 앞 표시와 그 뒤 공백은 세지 않는다.
local function choice_width(inlines)
  local w = 0
  local skip_space = false
  for i, el in ipairs(inlines) do
    if el.t == 'Str' then
      local s = el.text
      if i == 1 and first_cp(s) and is_circled(first_cp(s)) then
        s = s:sub(utf8.offset(s, 2))
        skip_space = (s == '')
      end
      w = w + text_width(s)
    elseif el.t == 'Space' then
      if skip_space then skip_space = false else w = w + 1 end
    elseif el.t == 'Math' then
      skip_space = false
      w = w + tex_width(el.text)
    else
      skip_space = false
      w = w + text_width(pandoc.utils.stringify(el))
    end
  end
  return w
end

------------------------------------------------------------------------
-- 구역 처리
------------------------------------------------------------------------

-- 단락 안 줄바꿈(SoftBreak/LineBreak) 기준으로 줄 목록을 만든다.
local function split_lines(blocks)
  local lines = pandoc.List()
  for _, b in ipairs(blocks) do
    if b.t == 'Para' or b.t == 'Plain' then
      local cur = pandoc.List()
      for _, el in ipairs(b.content) do
        if el.t == 'SoftBreak' or el.t == 'LineBreak' then
          if #trim(cur) > 0 then lines:insert(trim(cur)) end
          cur = pandoc.List()
        else
          cur:insert(el)
        end
      end
      if #trim(cur) > 0 then lines:insert(trim(cur)) end
    end
  end
  return lines
end

-- 정답 구역에서 객관식 정답 번호(1~5)를 얻는다. 아니면 nil.
local function choice_index(answer_inlines)
  if not answer_inlines then return nil end
  local s = pandoc.utils.stringify(answer_inlines):gsub('%s', '')
  if utf8.len(s) == 1 then
    local cp = first_cp(s)
    if is_circled(cp) then return cp - 0x2460 + 1 end
  end
  return nil
end

local function make_choices(div, correct)
  local items = split_lines(div.content)
  local maxw = 0
  for _, it in ipairs(items) do maxw = math.max(maxw, choice_width(it)) end
  local style, per_line
  if maxw <= CHOICES5_MAX then style, per_line = 'Choices5', 5
  elseif maxw <= CHOICES3_MAX then style, per_line = 'Choices3', 3
  else style, per_line = 'Choices1', 1 end

  local out = pandoc.List()
  local cur = pandoc.List()
  for i, it in ipairs(items) do
    local content = it
    if ANSWERS and correct == i then
      content = pandoc.List({ styled_span('CorrectChoice', it) })
    end
    if #cur > 0 then cur:insert(TAB()) end
    cur:extend(content)
    if i % per_line == 0 or i == #items then
      out:insert(styled_div(style, { pandoc.Para(cur) }))
      cur = pandoc.List()
    end
  end
  return out
end

local function make_bogi(div)
  local out = pandoc.List()
  out:insert(styled_div('BogiTitle', { pandoc.Para({ pandoc.Str('<보'), pandoc.Space(), pandoc.Str('기>') }) }))
  for _, line in ipairs(split_lines(div.content)) do
    out:insert(styled_div('BogiBox', { pandoc.Para(line) }))
  end
  return out
end

local function is_image_para(b)
  if b.t ~= 'Para' and b.t ~= 'Plain' then return false end
  local has = false
  for _, el in ipairs(b.content) do
    if el.t == 'Image' then has = true
    elseif not is_blank(el) then return false end
  end
  return has
end

-- 표: 열 너비를 본문 너비 44% / 열 수로 다시 정한다.
local function fit_table(tbl)
  local n = #tbl.colspecs
  if n == 0 then return tbl end
  for i, cs in ipairs(tbl.colspecs) do
    tbl.colspecs[i] = { cs[1], TABLE_RATIO / n }
  end
  return tbl
end

-- 단락을 블록 수식 앞뒤로 나눈다(Pandoc도 Word에서 같은 위치로 단락을 나눈다).
-- 반환: { {math=bool, inlines=List}, ... }
local function split_display(inlines)
  local parts = {}
  local cur = pandoc.List()
  for _, el in ipairs(inlines) do
    if el.t == 'Math' and el.mathtype == 'DisplayMath' then
      if #trim(cur) > 0 then table.insert(parts, { math = false, inlines = trim(cur) }) end
      table.insert(parts, { math = true, inlines = pandoc.List({ el }) })
      cur = pandoc.List()
    else
      cur:insert(el)
    end
  end
  if #trim(cur) > 0 then table.insert(parts, { math = false, inlines = trim(cur) }) end
  return parts
end

------------------------------------------------------------------------
-- 본문·공통 지문의 줄바꿈(docs/manuscript-format.md "본문 줄바꿈")
--
-- 원고의 줄바꿈은 Pandoc에서 SoftBreak(Word에서 공백)가 된다. 저장된 본문은 줄 그대로 두고 여기서만 판단한다.
-- 모든 줄을 살리지 않는다: 교과서 원문은 그림 옆 좁은 칸의 글자 줄바꿈("오른쪽 그림과 같은 삼각기 ⏎ 둥에서")이 많아
-- 그대로 살리면 문장이 끊긴다(샘플 3권 74곳 중 16곳). 아래에 해당하는 줄바꿈만 Word 줄바꿈(LineBreak)으로 바꾸고
-- 나머지는 SoftBreak 그대로 둔다. 수식·표는 Pandoc이 이미 한 덩어리로 읽었으므로 그 안의 줄은 여기까지 오지 않는다.
--   - 다음 줄이 항목으로 시작: (1) 1) ⑴ ① ㄱ. 가. (가) - · • ※ (단, (단위
--   - 이 줄이 문장 부호로 끝남(. ? ! :), 온통 괄호인 줄("(단위: 회)"), 짧은 이름 줄("보기", "민호")
--   - 두 줄 모두 한글이 없는 줄(자료 숫자 목록)
-- 그림만 있는 줄은 Figure 단락으로 뗀다("(1)"·"(2)"가 그림 옆에 붙지 않게).
------------------------------------------------------------------------
local MATH_MARK = '\1'     -- 줄 글자에서 수식 자리
local SHORT_LABEL_MAX = 4  -- 이름 줄로 보는 글자 수(공백 뺀)
local ITEM_SYLLABLES = {}
for _, cp in utf8.codes('가나다라마바사아자차카타파하') do ITEM_SYLLABLES[cp] = true end

local function line_text(line)
  local parts = {}
  for _, el in ipairs(line) do
    if el.t == 'Math' then table.insert(parts, MATH_MARK)
    elseif el.t == 'Space' then table.insert(parts, ' ')
    elseif el.t ~= 'Image' and el.t ~= 'RawInline' then table.insert(parts, pandoc.utils.stringify(el)) end
  end
  return table.concat(parts)
end

local function has_hangul(s)
  for _, cp in utf8.codes(s) do
    if (cp >= 0xAC00 and cp <= 0xD7A3) or (cp >= 0x1100 and cp <= 0x11FF) or (cp >= 0x3131 and cp <= 0x318E) then
      return true
    end
  end
  return false
end

-- 줄이 하위 문항·항목 표시로 시작하는가. "(1)에서 구한 값"처럼 번호 뒤에 글자가 바로 붙으면 항목이 아니다.
local function starts_item(s)
  local rest = s:match('^%(%d+%)(.*)$') or s:match('^%d+%)(.*)$')
  if rest and (rest == '' or rest:sub(1, 1) == ' ' or rest:sub(1, 1) == MATH_MARK) then return true end
  if s:match('^%- ') or s:match('^%(단[ ,:]') or s:match('^%(단위') then return true end
  local paren = s:sub(1, 1) == '('
  local start = paren and 2 or 1
  if start > #s or not utf8.len(s, start, start) then return false end
  local cp = utf8.codepoint(s, start)
  local after = s:sub(start + #utf8.char(cp))
  if paren then
    return ITEM_SYLLABLES[cp] == true and after:sub(1, 1) == ')'           -- (가)
  end
  if (cp >= 0x2474 and cp <= 0x2487) or (cp >= 0x2460 and cp <= 0x2473) then return true end   -- ⑴ ①
  if cp == 0x203B then return true end                                     -- ※
  if (cp == 0xB7 or cp == 0x2022) and after:sub(1, 1) == ' ' then return true end   -- · •
  if ((cp >= 0x3131 and cp <= 0x314E) or (cp >= 0x1100 and cp <= 0x1112)) and after:sub(1, 1) == '.' then
    return true                                                            -- ㄱ.
  end
  return ITEM_SYLLABLES[cp] == true and after:sub(1, 2) == '. '            -- 가.
end

local function is_short_label(s)
  if s:find(MATH_MARK, 1, true) or not has_hangul(s) then return false end
  return utf8.len((s:gsub('%s', ''))) <= SHORT_LABEL_MAX
end

-- 이 두 줄 사이의 줄바꿈을 Word에서도 살릴지
local function keep_line_break(line, next_line)
  local a, c = line_text(line), line_text(next_line)
  if starts_item(c) then return true end
  if a:match('[%.%?!:]$') or a:match('^%(.*%)$') or is_short_label(a) then return true end
  return not has_hangul(a) and not has_hangul(c)
end

local function is_image_line(line)
  local has = false
  for _, el in ipairs(line) do
    if el.t == 'Image' then has = true
    elseif not is_blank(el) then return false end
  end
  return has
end

-- 단락 내용을 블록 수식·그림 줄 앞뒤로 나누고 줄바꿈을 정한다. 반환: { {math=bool, figure=bool, inlines=List}, ... }
local function body_parts(inlines)
  local parts = {}
  for _, part in ipairs(split_display(inlines)) do
    if part.math then
      table.insert(parts, part)
    else
      local lines = { pandoc.List() }
      for _, el in ipairs(part.inlines) do
        if el.t == 'SoftBreak' then table.insert(lines, pandoc.List())
        else lines[#lines]:insert(el) end
      end
      local cur, prev = nil, nil
      local function flush()
        if cur then table.insert(parts, { math = false, inlines = cur }) end
        cur, prev = nil, nil
      end
      for _, raw_line in ipairs(lines) do
        local line = trim(raw_line)
        if is_image_line(line) then
          flush()
          table.insert(parts, { math = false, figure = true, inlines = line })
        elseif #line > 0 then
          if cur == nil then
            cur = pandoc.List(line)
          else
            cur:insert(keep_line_break(prev, line) and pandoc.LineBreak() or pandoc.SoftBreak())
            cur:extend(line)
          end
          prev = line
        end
      end
      flush()
    end
  end
  return parts
end

local function space_block(cm, keep_next)
  local twip = math.floor(cm * TWIP_PER_CM + 0.5)
  if twip < 20 then twip = 20 end
  local keep = keep_next and '<w:keepNext/>' or ''
  return pandoc.RawBlock('openxml',
    '<w:p><w:pPr>' .. keep ..
    '<w:spacing w:before="0" w:after="0" w:line="' .. twip .. '" w:lineRule="exact"/>' ..
    '<w:rPr><w:sz w:val="2"/></w:rPr></w:pPr></w:p>')
end

local function parse_cm(s)
  if not s then return nil end
  local v = s:match('^%s*([%d%.]+)%s*cm%s*$') or s:match('^%s*([%d%.]+)%s*$')
  return v and tonumber(v) or nil
end

-- 번호 + 탭. 정답지의 변형 문제는 탭 뒤에 작은 위첨자 "변형"을 붙인다(설계서 8장 "변형 문제 표시").
-- 번호 칸(0.75cm) 안에 넣으면 두 자리 번호에서 탭이 다음 칸으로 밀려 본문 시작 위치가 어긋나서 탭 뒤에 둔다.
-- ProblemNumber 글자라 역변환 비교에서 번호처럼 빠진다.
local function number_prefix(label, variant)
  local out = { styled_span('ProblemNumber', { pandoc.Str(label) }), TAB() }
  if variant and ANSWERS then
    table.insert(out, styled_span('ProblemNumber', { pandoc.Superscript({ pandoc.Str('변형') }) }))
    table.insert(out, pandoc.Space())
  end
  return out
end

------------------------------------------------------------------------
-- 정답지의 해설·채점 기준(설계서 8장 "답지 구성"). 학생용에서는 넣지 않는다.
------------------------------------------------------------------------

-- 해설 요약: 줄마다 Explanation 단락. 첫 줄 앞에 굵은 "해설".
local function make_explanation(div)
  local out = pandoc.List()
  local first = true
  for _, b in ipairs(div.content) do
    if b.t == 'Para' or b.t == 'Plain' then
      for _, line in ipairs(split_lines({ b })) do
        local content = pandoc.List()
        if first then
          content:insert(pandoc.Strong({ pandoc.Str('해설') }))
          content:insert(pandoc.Space())
          first = false
        end
        content:extend(line)
        out:insert(styled_div('Explanation', { pandoc.Para(content) }))
      end
    else
      out:insert(b)
    end
  end
  return out
end

local SCORE_DASH = { ['-'] = true, ['–'] = true, ['—'] = true }

-- 채점 기준 한 줄을 (기준, 배점)으로 나눈다. 맨 끝이 "- 20%"·"- 3점" 모양일 때만. 아니면 nil.
local function split_score(line)
  for j = #line, 2, -1 do
    local el = line[j]
    if el.t == 'Str' and SCORE_DASH[el.text] then
      local right = pandoc.List()
      for k = j + 1, #line do right:insert(line[k]) end
      local s = pandoc.utils.stringify(right):gsub('^%s+', ''):gsub('%s+$', '')
      if s:match('^%d+%s*%%$') or s:match('^%d+%s*점$') then
        return trim(pandoc.List({ table.unpack(line, 1, j - 1) })), trim(right)
      end
      return nil
    end
  end
  return nil
end

-- 채점 기준: Rubric 표. 원고가 LaTeX 표면(표 변환 필터가 Word 표로 바꿈) 그 표에 스타일만 입힌다.
-- 줄 글이면 줄마다 한 행, 모든 줄이 "기준 - 배점" 모양이면 배점 칸을 따로 둔다(정답지 단위 % 또는 점 그대로).
local function make_rubric(div)
  local out = pandoc.List()
  local lines = pandoc.List()
  for _, b in ipairs(div.content) do
    if b.t == 'Table' then
      b.attr = pandoc.Attr('', {}, { { 'custom-style', 'Rubric' } })
      out:insert(fit_table(b))
    elseif b.t == 'Para' or b.t == 'Plain' then
      lines:extend(split_lines({ b }))
    else
      out:insert(b)
    end
  end
  if #lines == 0 then return out end
  local split = {}
  local all = true
  for i, line in ipairs(lines) do
    local c, s = split_score(line)
    split[i] = c and { c, s } or nil
    if not c then all = false end
  end
  local aligns, widths, headers, rows
  if all then
    aligns = { pandoc.AlignLeft, pandoc.AlignCenter }
    widths = { TABLE_RATIO * 0.78, TABLE_RATIO * 0.22 }
    headers = { cell({ pandoc.Str('채점'), pandoc.Space(), pandoc.Str('기준') }), cell({ pandoc.Str('배점') }) }
    rows = {}
    for i = 1, #lines do table.insert(rows, { cell(split[i][1]), cell(split[i][2]) }) end
  else
    aligns = { pandoc.AlignLeft }
    widths = { TABLE_RATIO }
    headers = { cell({ pandoc.Str('채점'), pandoc.Space(), pandoc.Str('기준') }) }
    rows = {}
    for _, line in ipairs(lines) do table.insert(rows, { cell(line) }) end
  end
  local tbl = pandoc.utils.from_simple_table(pandoc.SimpleTable({}, aligns, widths, headers, rows))
  tbl.attr = pandoc.Attr('', {}, { { 'custom-style', 'Rubric' } })
  out:insert(tbl)
  return out
end

-- 유형 이름(유형 연습지): 문제 위 TypeLabel 단락(테두리 작은 글씨, 다음 단락과 함께). 원고는 problem 맨 앞 ::: typelabel
local function make_type_label(div)
  local out = pandoc.List()
  for _, line in ipairs(split_lines(div.content)) do
    out:insert(styled_div('TypeLabel', { pandoc.Para(line) }))
  end
  return out
end

local function is_type_label(b)
  return b.t == 'Div' and b.classes:includes('typelabel')
end

-- 오른쪽 그림(설계서 8장): 원고의 그림에 .side 표시가 있으면 글 왼쪽·그림 오른쪽. 테두리 없는 2칸 표(SideFigure)로 만든다.
-- 왼쪽 칸에는 번호와 이어진 본문 단락을 옮기고, 보기·보기 상자는 표 아래 단 전체 너비에 둔다. 글자는 그대로다.
local SIDE_GAP_CM = 0.3

function has_side_image(inlines)
  for _, el in ipairs(inlines) do
    if el.t == 'Image' and el.classes:includes('side') then return true end
  end
  return false
end

local function side_width_cm(inlines)
  for _, el in ipairs(inlines) do
    if el.t == 'Image' then return parse_cm(el.attributes['width']) end
  end
end

function wrap_side_figure(out, figure)
  local function is_body(b) return b.t == 'Div' and b.attributes['custom-style'] == 'Problem' end
  local first = nil
  for i, b in ipairs(out) do
    if is_body(b) then first = i; break end
  end
  if not first then return end
  local text = pandoc.List()
  while first <= #out and is_body(out[first]) do text:insert(out:remove(first)) end
  local column_cm = COLUMN_TWIP / TWIP_PER_CM
  local right = math.min(0.6, ((side_width_cm(figure) or column_cm / 2) + SIDE_GAP_CM) / column_cm)
  local tbl = pandoc.utils.from_simple_table(pandoc.SimpleTable({}, { pandoc.AlignLeft, pandoc.AlignCenter },
    { 1 - right, right }, {}, { { text, { styled_div('Figure', { pandoc.Para(figure) }) } } }))
  tbl.attr = pandoc.Attr('', {}, { { 'custom-style', 'SideFigure' } })
  out:insert(first, tbl)
end

-- problem 구역 → 블록 목록. label_done이면 유형 이름을 이미 앞(묶음 공통 지문 위)에 놓았다
local function make_problem(div, keep_after, label_done)
  local num = div.attributes['num'] or '?'
  local source = div.attributes['source']
  -- 글 정답이 없을 때 '정답 미입력' 대신 쓸 안내(정답이 그림인 문제, 11-08)
  local answer_note = div.attributes['answer-note']
  local space_cm = parse_cm(div.attributes['space'])
  local variant = div.attributes['variant'] == 'true'

  -- 정답 먼저 찾는다(보기 강조에 필요).
  local answer_inlines = nil
  for _, b in ipairs(div.content) do
    if b.t == 'Div' and b.classes:includes('answer') then
      answer_inlines = pandoc.List()
      for _, ab in ipairs(b.content) do
        if ab.content then
          if #answer_inlines > 0 then answer_inlines:insert(pandoc.Space()) end
          answer_inlines:extend(trim(ab.content))
        end
      end
    end
  end
  table.insert(answer_rows, { num = num, inlines = answer_inlines, source = source, note = answer_note, section = #sections })
  local correct = choice_index(answer_inlines)

  local out = pandoc.List()
  local numbered = false
  local side_figure = nil   -- 오른쪽에 놓을 그림(원고의 .side 표시)
  if not label_done then
    for _, b in ipairs(div.content) do
      if is_type_label(b) then out:extend(make_type_label(b)) end
    end
  end

  local function problem_para(inlines, is_math)
    local content = pandoc.List()
    if not numbered then
      content:extend(number_prefix(num .. '.', variant))
      numbered = true
    elseif not is_math then
      content:insert(TAB())       -- 이어지는 단락도 번호 칸 뒤에서 시작
    end
    content:extend(inlines)
    out:insert(styled_div('Problem', { pandoc.Para(content) }))
  end

  for _, b in ipairs(div.content) do
    if is_type_label(b) then
      -- 맨 앞에서 이미 넣었다
    elseif b.t == 'Div' and b.classes:includes('choices') and b.classes:includes('image') then
      -- 그림형 보기(설계서 9장): 보기 영역 전체가 그림 1장. 번호·배치는 그림 속 원본 그대로이므로
      -- 보기 배치 계산·정답 강조를 하지 않고 그림 단락(Figure: 가운데, 다음 단락과 함께)으로 둔다.
      if not numbered then problem_para({}, false) end
      for _, cb in ipairs(b.content) do
        if is_image_para(cb) then
          out:insert(styled_div('Figure', { pandoc.Para(cb.content) }))
        else
          out:insert(cb)
        end
      end
    elseif b.t == 'Div' and b.classes:includes('choices') then
      out:extend(make_choices(b, correct))
    elseif b.t == 'Div' and b.classes:includes('bogi') then
      out:extend(make_bogi(b))
    elseif b.t == 'Div' and b.classes:includes('answer') then
      -- 정답 줄은 아래에서 한 번만 넣는다.
    elseif b.t == 'Div' and (b.classes:includes('explanation') or b.classes:includes('rubric')) then
      -- 해설·채점 기준은 정답 줄 뒤에(정답지만). 학생용에서는 지운다.
    elseif is_image_para(b) then
      if not numbered then problem_para({}, false) end
      if has_side_image(b.content) then
        side_figure = b.content
      else
        out:insert(styled_div('Figure', { pandoc.Para(b.content) }))
      end
    elseif b.t == 'Para' or b.t == 'Plain' then
      for _, part in ipairs(body_parts(b.content)) do
        if part.figure and has_side_image(part.inlines) then
          if not numbered then problem_para({}, false) end
          side_figure = part.inlines
        elseif part.figure then
          if not numbered then problem_para({}, false) end
          out:insert(styled_div('Figure', { pandoc.Para(part.inlines) }))
        else
          problem_para(part.inlines, part.math)
        end
      end
    elseif b.t == 'Table' then
      if not numbered then problem_para({}, false) end
      out:insert(fit_table(b))
    else
      out:insert(b)
    end
  end
  if not numbered then problem_para({}, false) end
  if side_figure then wrap_side_figure(out, side_figure) end

  if ANSWERS then
    local line
    if answer_inlines and #answer_inlines > 0 then
      line = pandoc.List({ pandoc.Str('정답'), pandoc.Space() })
      -- 하위 문항별 정답("(1) …" 한 줄씩)은 정답 줄 안에서도 줄을 바꾼다
      for _, el in ipairs(answer_inlines) do
        line:insert(el.t == 'SoftBreak' and pandoc.LineBreak() or el)
      end
    else
      local text = (answer_note and answer_note ~= '') and answer_note or '정답 미입력'
      if source and source ~= '' then text = text .. ' · 출처: ' .. source end
      line = pandoc.List({ pandoc.Str(text) })
    end
    out:insert(styled_div('Answer', { pandoc.Para(line) }))
    for _, b in ipairs(div.content) do
      if b.t == 'Div' and b.classes:includes('explanation') then
        out:extend(make_explanation(b))
      elseif b.t == 'Div' and b.classes:includes('rubric') then
        out:extend(make_rubric(b))
      end
    end
  end

  out:insert(space_block(space_cm or 0, keep_after))
  return out
end

-- group 구역 → 공통 지문(GroupStem) + 하위 문제. 끝 문제 전까지 모두 "다음 단락과 함께".
local function make_group(div)
  local range = div.attributes['range']
  local out = pandoc.List()
  local problems = {}
  for _, b in ipairs(div.content) do
    if b.t == 'Div' and b.classes:includes('problem') then table.insert(problems, b) end
  end
  -- 첫 하위 문제의 유형 이름은 공통 지문 위에 놓는다(유형 이름이 묶음 전체의 머리가 되게)
  if #problems > 0 then
    for _, pb in ipairs(problems[1].content) do
      if is_type_label(pb) then out:extend(make_type_label(pb)) end
    end
  end
  local labeled = false
  local done = 0
  for _, b in ipairs(div.content) do
    if b.t == 'Div' and b.classes:includes('problem') then
      done = done + 1
      out:extend(make_problem(b, done < #problems, done == 1))
    elseif is_image_para(b) then
      out:insert(styled_div('Figure', { pandoc.Para(b.content) }))
    elseif b.t == 'Para' or b.t == 'Plain' then
      for _, part in ipairs(body_parts(b.content)) do
        if part.figure then
          out:insert(styled_div('Figure', { pandoc.Para(part.inlines) }))
        else
          local content = pandoc.List()
          if not labeled and range then
            content:insert(styled_span('ProblemNumber', { pandoc.Str('[' .. range .. ']') }))
            content:insert(pandoc.Space())
            labeled = true
          end
          content:extend(part.inlines)
          out:insert(styled_div('GroupStem', { pandoc.Para(content) }))
        end
      end
    elseif b.t == 'Table' then
      out:insert(fit_table(b))
    else
      out:insert(b)
    end
  end
  return out
end

------------------------------------------------------------------------
-- 정답표(정답지 첫 쪽)
------------------------------------------------------------------------

local function answer_table(answer_rows)
  local pairs_per_row = 2
  local aligns, widths, headers = {}, {}, {}
  for _ = 1, pairs_per_row do
    table.insert(aligns, pandoc.AlignCenter); table.insert(widths, 0.12)
    table.insert(aligns, pandoc.AlignCenter); table.insert(widths, TABLE_RATIO / pairs_per_row - 0.12)
    table.insert(headers, cell({ pandoc.Str('번호') }))
    table.insert(headers, cell({ pandoc.Str('정답') }))
  end
  local rows = {}
  local row = {}
  for _, r in ipairs(answer_rows) do
    local ans
    if r.inlines and #r.inlines > 0 then
      ans = r.inlines
    else
      local text = (r.note and r.note ~= '') and r.note or '미입력'
      if r.source and r.source ~= '' then text = text .. ' · 출처: ' .. r.source end
      ans = { pandoc.Str(text) }
    end
    table.insert(row, cell({ pandoc.Str(r.num) }))
    table.insert(row, cell(ans))
    if #row == pairs_per_row * 2 then table.insert(rows, row); row = {} end
  end
  if #row > 0 then
    while #row < pairs_per_row * 2 do table.insert(row, cell({})) end
    table.insert(rows, row)
  end
  local tbl = pandoc.utils.from_simple_table(pandoc.SimpleTable({}, aligns, widths, headers, rows))
  tbl.attr = pandoc.Attr('', {}, { { 'custom-style', 'AnswerTable' } })
  return tbl
end

------------------------------------------------------------------------
-- 첫 쪽 난이도 정리(설계서 8장): 띠 그래프 그림 + 번호별 난이도 표(DifficultyTable). 학생용·정답지 모두.
-- 원고: ::: difficulty 안에 그림 단락 하나와 "번호 난이도" 줄들
------------------------------------------------------------------------
local DIFFICULTY_PER_ROW = 10

local function make_difficulty(div)
  local out = pandoc.List()
  local entries = {}
  for _, b in ipairs(div.content) do
    if is_image_para(b) then
      out:insert(styled_div('Figure', { pandoc.Para(b.content) }))
    elseif b.t == 'Para' or b.t == 'Plain' then
      for _, line in ipairs(split_lines({ b })) do
        local s = pandoc.utils.stringify(line)
        local num, level = s:match('^(%S+)%s+(%S+)$')
        if num then table.insert(entries, { num = num, level = level }) end
      end
    end
  end
  if #entries == 0 then return out end

  -- 한 줄에 10문항: "번호" 행과 "난이도" 행을 번갈아 둔다(2단 한 칸 너비 안에 들어가게)
  -- 유형 연습지는 회차마다 번호가 1부터 다시 시작한다: 번호가 1로 돌아가면 표의 새 줄에서 시작한다
  local segments = { {} }
  for k, e in ipairs(entries) do
    if k > 1 and e.num == '1' then table.insert(segments, {}) end
    table.insert(segments[#segments], e)
  end
  local longest = 0
  for _, seg in ipairs(segments) do longest = math.max(longest, #seg) end
  local per_row = math.min(DIFFICULTY_PER_ROW, longest)
  -- 머리 칸 "난이도"가 "난이 / 도"로 나뉘지 않는 너비(단 8.2cm × 0.19 ≈ 1.56cm, 칸 여백은 형식 파일에서 0.07cm)
  local label_w = 0.19
  local aligns, widths = { pandoc.AlignCenter }, { label_w }
  for _ = 1, per_row do
    table.insert(aligns, pandoc.AlignCenter)
    table.insert(widths, (TABLE_RATIO - label_w) / per_row)
  end
  local rows = {}
  for _, seg in ipairs(segments) do
    for start = 1, #seg, per_row do
      local nums = { cell({ pandoc.Strong({ pandoc.Str('번호') }) }) }
      local levels = { cell({ pandoc.Strong({ pandoc.Str('난이도') }) }) }
      for k = start, start + per_row - 1 do
        local e = seg[k]
        table.insert(nums, cell(e and { pandoc.Str(e.num) } or {}))
        table.insert(levels, cell(e and { pandoc.Str(e.level) } or {}))
      end
      table.insert(rows, nums)
      table.insert(rows, levels)
    end
  end
  local tbl = pandoc.utils.from_simple_table(pandoc.SimpleTable({}, aligns, widths, {}, rows))
  tbl.attr = pandoc.Attr('', {}, { { 'custom-style', 'DifficultyTable' } })
  out:insert(tbl)
  out:insert(space_block(0.3, false))
  return out
end

------------------------------------------------------------------------

-- 네모 빈칸 □: Word는 이 글자를 영문 글꼴로 그려 아주 작게 찍힌다. 한글 글꼴로 그리게 한다(글자는 그대로라 역변환 비교에 영향이 없다)
local BOX = '□'

function box_runs(el)
  if not el.text:find(BOX, 1, true) then return nil end
  local out = pandoc.List()
  local at = 1
  while true do
    local from, to = el.text:find(BOX, at, true)
    if not from then break end
    if from > at then out:insert(pandoc.Str(el.text:sub(at, from - 1))) end
    out:insert(pandoc.RawInline('openxml', '<w:r><w:rPr><w:rFonts w:hint="eastAsia"/></w:rPr><w:t>' .. BOX .. '</w:t></w:r>'))
    at = to + 1
  end
  if at <= #el.text then out:insert(pandoc.Str(el.text:sub(at))) end
  return out
end

function Pandoc(doc)
  local a = doc.meta.answers
  ANSWERS = (a == true) or (a ~= nil and pandoc.utils.stringify(a) == 'true')
  CHOICES5_MAX = tonumber(doc.meta['choices5-max'] and pandoc.utils.stringify(doc.meta['choices5-max'])) or CHOICES5_MAX
  CHOICES3_MAX = tonumber(doc.meta['choices3-max'] and pandoc.utils.stringify(doc.meta['choices3-max'])) or CHOICES3_MAX
  answer_rows = {}
  sections = {}

  local body = pandoc.List()
  local difficulty = pandoc.List()
  for _, b in ipairs(doc.blocks) do
    if b.t == 'Div' and b.classes:includes('difficulty') then
      difficulty:extend(make_difficulty(b))
    elseif b.t == 'Div' and b.classes:includes('section') then
      -- 유형 연습지 회차 제목: 둘째 회차부터는 새 쪽에서 시작한다(앞에 문제가 있을 때만)
      if #answer_rows > 0 then
        body:insert(pandoc.RawBlock('openxml', '<w:p><w:r><w:br w:type="page"/></w:r></w:p>'))
      end
      local title = pandoc.List()
      for _, line in ipairs(split_lines(b.content)) do
        if #title > 0 then title:insert(pandoc.Space()) end
        title:extend(line)
      end
      table.insert(sections, title)
      body:insert(styled_div('SectionTitle', { pandoc.Para(title) }))
    elseif b.t == 'Div' and b.classes:includes('problem') then
      body:extend(make_problem(b, false))
    elseif b.t == 'Div' and b.classes:includes('group') then
      body:extend(make_group(b))
    else
      body:insert(b)
    end
  end

  if ANSWERS then
    local head = pandoc.List()
    head:insert(styled_div('Answer', { pandoc.Para({ pandoc.Str('빠른'), pandoc.Space(), pandoc.Str('정답표') }) }))
    if #sections == 0 then
      head:insert(answer_table(answer_rows))
    else
      -- 유형 연습지: 회차마다 번호가 1부터라 회차 제목(Answer 단락) 아래 표를 따로 둔다
      for s = 0, #sections do
        local rows = {}
        for _, r in ipairs(answer_rows) do
          if r.section == s then table.insert(rows, r) end
        end
        if #rows > 0 then
          if s > 0 then head:insert(styled_div('Answer', { pandoc.Para(sections[s]) })) end
          head:insert(answer_table(rows))
        end
      end
    end
    head:insert(pandoc.RawBlock('openxml', '<w:p><w:r><w:br w:type="page"/></w:r></w:p>'))
    head:extend(body)
    body = head
  end
  -- 난이도 정리는 첫 쪽 머리말 바로 아래(정답지는 빠른 정답표보다 앞)
  difficulty:extend(body)
  body = difficulty

  doc.blocks = pandoc.Blocks(body):walk({ Str = box_runs })
  return doc
end
