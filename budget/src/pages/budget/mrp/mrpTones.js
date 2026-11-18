/** 浅蓝玻璃主色 + 状态色（对照设计稿） */
export const MRP_TONES = {
  blue: ['#E8F2FF', '#2F7CF6'],
  cyan: ['#E3F0FF', '#3D8BFF'],
  amber: ['#FFF4E5', '#E0952E'],
  red: ['#FDECEC', '#E56B6B'],
  green: ['#E6F7F0', '#3BB68A'],
  violet: ['#F0EEF8', '#7B74C8'],
  neutral: ['#EEF2F7', '#7A8798']
}

export function toneBg(tone) {
  return (MRP_TONES[tone] || MRP_TONES.blue)[0]
}

export function toneFg(tone) {
  return (MRP_TONES[tone] || MRP_TONES.blue)[1]
}
