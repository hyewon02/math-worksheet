--[[
LaTeX 표 변환 필터 (설계서 9장 "표" 1, 13장 "표 저장 형식 (10-09)")

Mathpix는 표를 LaTeX(\begin{tabular}, 제목이 있으면 \begin{table})로 주고, 본문에는 받은 그대로 저장한다.
원고를 markdown으로 읽으면 이 덩어리는 RawBlock/RawInline(tex)이 되어 Word에서 경고 없이 사라진다.
이 필터가 그 덩어리만 Pandoc LaTeX 읽기(pandoc.read)로 Table 블록으로 바꾼다.

쓰는 곳(모두 같은 필터): 문제지 생성(worksheet.lua보다 먼저), 시험 변환, 역변환 비교의 원고 쪽 읽기.

지키는 것
  - tabular / table 환경만 바꾼다. 다른 raw는 그대로 둔다(역변환 비교가 "Word에 나오지 않는 LaTeX"로 잡는다).
  - 칸 글자를 고치지 않는다. 해석은 Pandoc LaTeX 읽기에 맡긴다.
  - 모르는 명령은 raw로 남긴다(latex+raw_tex). 기본 읽기는 모르는 명령을 조용히 버리기 때문이다.
    남은 raw는 Word에 나오지 않으므로 역변환 비교가 오류로 잡는다.
  - 바꾸지 않고 raw로 두는 경우: 이스케이프되지 않은 %가 있음(LaTeX에서는 줄 끝까지 주석이라 글자가 사라짐),
    읽기 실패, 결과에 표가 없음. 모두 Word에서 빠지므로 역변환 비교가 잡는다.
  - 표 환경 안의 글자 없는 배치 명령(\captionsetup{...}, \centering)만 버린다. 표 제목 "표 1:" 숨김·가운데 정렬
    지시라 Word 표에 옮길 글자가 없다(형식 파일 Table 스타일이 가운데 정렬).
]]

local READER = 'latex+raw_tex'

-- 글자 없는 배치 명령(표 환경 안에서만 버린다)
local LAYOUT_ONLY = {
  '^\\captionsetup%s*%b{}%s*$',
  '^\\centering%s*$',
}

local function is_tex(format)
  return format == 'tex' or format == 'latex'
end

local function trim(s)
  return (s:gsub('^%s+', ''):gsub('%s+$', ''))
end

-- 덩어리 전체가 tabular 또는 table 환경 하나인가
local function table_env(text)
  local t = trim(text)
  local env = t:match('^\\begin%s*{(tabular)}') or t:match('^\\begin%s*{(table)}')
  if not env then return nil end
  local tail = '\\end{' .. env .. '}'
  if t:sub(-#tail) ~= tail then return nil end
  return env
end

-- 이스케이프되지 않은 % (\%는 글자 %)
local function has_comment(text)
  local i = 1
  while true do
    local p = text:find('%', i, true)
    if not p then return false end
    local slashes = 0
    local j = p - 1
    while j >= 1 and text:sub(j, j) == '\\' do
      slashes = slashes + 1
      j = j - 1
    end
    if slashes % 2 == 0 then return true end
    i = p + 1
  end
end

local function layout_only(block)
  if block.t ~= 'RawBlock' or not is_tex(block.format) then return false end
  local t = trim(block.text)
  for _, pattern in ipairs(LAYOUT_ONLY) do
    if t:match(pattern) then return true end
  end
  return false
end

-- 표 덩어리 → 블록 목록. 바꾸지 못하면 nil(원래 raw를 그대로 둔다)
local function convert(text)
  if not table_env(text) or has_comment(text) then return nil end
  local ok, doc = pcall(pandoc.read, text, READER)
  if not ok then return nil end
  local out = pandoc.List()
  local tables = 0
  for _, b in ipairs(doc.blocks) do
    if b.t == 'Table' then tables = tables + 1 end
    if not layout_only(b) then out:insert(b) end
  end
  if tables == 0 then return nil end
  return out
end

local function RawBlock(el)
  if not is_tex(el.format) then return nil end
  return convert(el.text)
end

-- 단락 중간에 붙은 표(RawInline): 표 앞 글자 / 표 / 표 뒤 글자로 단락을 나눈다.
local function is_blank(el)
  return el.t == 'Space' or el.t == 'SoftBreak' or el.t == 'LineBreak'
end

local function strip(inlines)
  local out = pandoc.List(inlines)
  while #out > 0 and is_blank(out[1]) do out:remove(1) end
  while #out > 0 and is_blank(out[#out]) do out:remove(#out) end
  return out
end

local function split_para(el)
  local blocks = pandoc.List()
  local cur = pandoc.List()
  local changed = false
  local function flush()
    local inl = strip(cur)
    if #inl > 0 then blocks:insert(el.t == 'Plain' and pandoc.Plain(inl) or pandoc.Para(inl)) end
    cur = pandoc.List()
  end
  for _, x in ipairs(el.content) do
    local converted = (x.t == 'RawInline' and is_tex(x.format)) and convert(x.text) or nil
    if converted then
      flush()
      blocks:extend(converted)
      changed = true
    else
      cur:insert(x)
    end
  end
  if not changed then return nil end
  flush()
  return blocks
end

return {
  { RawBlock = RawBlock, Para = split_para, Plain = split_para },
}
