/* RM 账本 · parsing engine
 * Turns quick text / dictated speech / pasted bank & TNG notifications into transactions.
 * Pure functions, no DOM. Used by the web app (window.RMParse) and testable in Node.
 */
(function (root) {
  'use strict';

  // ---------- categories ----------
  const OUT = [
    { k: 'food', n: '餐饮', c: '餐', kw: ['餐', '饭', '宵夜', '夜宵', '下午茶', '吃', '咖啡', '奶茶', '饮料', '喝', '茶', '面条', '面包', '拉面', '炒面', '云吞面', '板面', '米粉', '粿条', '粥', '包子', '点心', '外卖', '火锅', '烧烤', '肉骨茶', '鸡饭', '煮炒', '甜品', '蛋糕', '星巴克', '麦当劳', '肯德基', '必胜客', '瑞幸', '蜜雪', 'kopi', 'kopitiam', 'teh', 'nasi', 'mee', 'roti', 'mamak', 'makan', 'minum', 'food', 'restaurant', 'restoran', 'cafe', 'café', 'coffee', 'starbucks', 'zus', 'tealive', 'chagee', 'mixue', 'bask bear', 'kenangan', 'luckin', 'mcd', 'mcdonald', 'kfc', 'burger', 'pizza', 'domino', 'subway', 'texas chicken', 'marrybrown', 'secret recipe', 'oldtown', 'papparich', 'sushi', 'bakery', 'grabfood', 'grab food', 'foodpanda', 'shopeefood', 'lunch', 'dinner', 'breakfast', 'supper', 'drink', 'dim sum', 'tapau', 'bubble tea', 'boba', 'dessert', 'cake'] },
    { k: 'grocery', n: '超市日用', c: '日', kw: ['runcit', 'minimarket', 'pasar', '超市', '买菜', '菜市', '巴刹', '水果', '日用', '纸巾', '洗衣', '99 speedmart', 'speedmart', 'lotus', 'tesco', 'aeon', 'giant', 'mydin', 'jaya grocer', 'village grocer', 'econsave', 'nsk', 'family mart', 'familymart', '7-eleven', '7eleven', '7 eleven', 'kk mart', 'kk super', 'cs grocer', 'hero market', 'grabmart', 'pasar', 'grocer', 'supermarket'] },
    { k: 'bills', n: '账单缴费', c: '账', kw: ['电费', '水费', '网费', '话费', '电话费', '手机费', '月费', '订阅', '保险', '门牌税', '地税', 'tnb', 'tenaga', 'unifi', 'maxis', 'celcom', 'digi', 'u mobile', 'umobile', 'yes 5g', 'hotlink', 'xpax', 'tonewow', 'redone', 'astro', 'indah water', 'air selangor', 'water bill', 'bill', 'jompay', 'netflix', 'spotify', 'youtube premium', 'disney', 'icloud', 'google one', 'subscription', 'insurance', 'takaful', 'prudential', 'great eastern', 'aia', 'allianz', 'etiqa', 'cukai', 'assessment', 'quit rent', 'postpaid', 'prepaid'] },
    { k: 'health', n: '医疗', c: '医', kw: ['药', '医', '诊所', '看病', '牙', '体检', '保健', '维他命', 'clinic', 'klinik', 'hospital', 'pharmacy', 'farmasi', 'doctor', 'dental', 'dentist', 'caring', 'watsons', 'guardian', 'aa pharmacy', 'big pharmacy', 'alpro', 'medical', 'ubat', 'vitamin'] },
    { k: 'transport', n: '交通', c: '行', kw: ['grab', 'taxi', '打车', '的士', '出租车', '加油', '汽油', '油钱', '车费', '停车', '泊车', '过路费', '巴士', '地铁', '捷运', '火车', '机票', '洗车', '路税', '修车', '保养', '轮胎', '机场', 'petrol', 'shell', 'petronas', 'caltex', 'bhp', 'petron', 'setel', 'toll', 'tol', 'plus', 'smart tag', 'parking', 'parkir', 'lrt', 'mrt', 'ktm', 'monorail', 'rapidkl', 'rapid kl', 'bus', 'ets', 'airasia', 'firefly', 'batik air', 'flight', 'car wash', 'jpj', 'road tax', 'indrive', 'maxim', 'airport', 'tyre', 'e-hailing'] },
    { k: 'shopping', n: '购物', c: '购', kw: ['shopee', 'lazada', 'tiktok shop', 'taobao', '淘宝', '网购', '购物', '衣服', '裤', '鞋', '包包', '化妆', '护肤', '面膜', '电器', '买', 'uniqlo', 'h&m', 'zara', 'padini', 'mr diy', 'mrdiy', 'ikea', 'daiso', 'eco shop', 'ecoshop', 'popular', 'senheng', 'harvey norman', 'courts', 'machines', 'apple store', 'mall', 'shopping', 'clothes', 'shoes'] },
    { k: 'fun', n: '娱乐', c: '乐', kw: ['电影', '看戏', '游戏', '旅游', '旅行', '酒店', '民宿', '健身', '门票', '演唱会', '云顶', 'movie', 'cinema', 'gsc', 'tgv', 'mbo', 'ktv', 'karaoke', 'game', 'steam', 'playstation', 'nintendo', 'travel', 'hotel', 'airbnb', 'agoda', 'booking.com', 'klook', 'gym', 'ticket', 'concert', 'bowling', 'genting'] },
    { k: 'home', n: '住房', c: '住', kw: ['房租', '租金', '租房', '房贷', '管理费', '物业', '装修', '家具', 'rent', 'sewa', 'mortgage', 'ansuran', 'maintenance fee', 'furniture', 'renovation'] },
    { k: 'edu', n: '教育', c: '学', kw: ['学费', '补习', '课', '书', '文具', '幼儿园', 'tuition', 'school', 'yuran', 'course', 'udemy', 'tadika', 'stationery', 'book'] },
    { k: 'gift', n: '人情红包', c: '礼', kw: ['红包', '礼物', '礼金', '人情', '送礼', '帛金', '白金', '家用', 'angpau', 'ang pau', 'ang pow', 'duit raya', 'gift', 'hadiah'] },
    { k: 'transfer', n: '转账', c: '转', kw: ['转账', '转给', 'transfer', 'duitnow', 'ibg', 'pindahan', 'fund transfer'] },
    { k: 'other', n: '其他', c: '其', kw: [] }
  ];
  const IN = [
    { k: 'repay', n: '还款', c: '还', kw: ['还款', '还钱', '还你', '还我', 'repay', 'pay back', 'payback', 'bayar balik hutang', 'hutang'] },
    { k: 'salary', n: '工资', c: '薪', kw: ['工资', '薪水', '薪资', '奖金', '花红', '佣金', '津贴', 'salary', 'gaji', 'payroll', 'bonus', 'commission', 'allowance', 'elaun'] },
    { k: 'refund', n: '退款返现', c: '退', kw: ['退款', '退钱', '返现', '回扣', 'refund', 'cashback', 'rebate', 'reversal', 'pemulangan', 'bayaran balik'] },
    { k: 'transfer_in', n: '转入', c: '入', kw: ['转入', '收到', '转账', '红包', 'received', 'receive', 'transfer', 'duitnow', 'terima', 'incoming', 'angpau'] },
    { k: 'other_in', n: '其他收入', c: '收', kw: [] }
  ];

  const escRe = s => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  function compile(list) {
    for (const c of list) {
      c.tests = c.kw.map(k => {
        if (/^[a-z0-9 .&'-]+$/.test(k) && k.length <= 4) {
          const re = new RegExp('(^|[^a-z0-9])' + escRe(k) + '(?![a-z0-9])');
          return s => re.test(s);
        }
        return s => s.includes(k);
      });
    }
  }
  compile(OUT); compile(IN);
  const CAT = {};
  for (const c of OUT.concat(IN)) CAT[c.k] = c;

  function guessCategory(text, type) {
    const s = String(text || '').toLowerCase();
    const list = type === 'in' ? IN : OUT;
    for (const c of list) if (c.tests.some(t => t(s))) return c.k;
    return type === 'in' ? 'other_in' : 'other';
  }

  // ---------- numbers ----------
  const toHalf = s => String(s || '')
    .replace(/[！-～]/g, ch => String.fromCharCode(ch.charCodeAt(0) - 0xFEE0))
    .replace(/　/g, ' ');

  const CD = { '零': 0, '〇': 0, '一': 1, '二': 2, '两': 2, '俩': 2, '三': 3, '四': 4, '五': 5, '六': 6, '七': 7, '八': 8, '九': 9 };
  const CU = { '十': 10, '百': 100, '千': 1000 };

  function cnInt(s) {
    if (!s) return NaN;
    if (!/[十百千万]/.test(s)) {
      let r = '';
      for (const ch of s) { if (CD[ch] === undefined) return NaN; r += CD[ch]; }
      return Number(r);
    }
    const w = s.indexOf('万');
    if (w >= 0) {
      const hi = s.slice(0, w), lo = s.slice(w + 1);
      const h = hi ? cnInt(hi) : 1;
      let l = 0;
      if (lo) l = (lo.length === 1 && CD[lo] !== undefined) ? CD[lo] * 1000 : cnInt(lo.replace(/^[零〇]/, ''));
      return h * 10000 + (l || 0);
    }
    let total = 0, num = 0, lastU = 0, zero = false;
    for (const ch of s) {
      if (CD[ch] !== undefined) { num = CD[ch]; if (CD[ch] === 0) zero = true; }
      else if (CU[ch]) { total += (num || (ch === '十' ? 1 : 0)) * CU[ch]; num = 0; lastU = CU[ch]; }
      else return NaN;
    }
    if (num && lastU >= 100 && !zero) num = num * lastU / 10; // 一百五 = 150, 两千三 = 2300
    return total + num;
  }

  function cnNum(s) {
    const i = s.indexOf('点');
    if (i < 0) return cnInt(s);
    const a = s.slice(0, i), b = s.slice(i + 1);
    const ip = a ? cnInt(a) : 0;
    let f = '';
    for (const ch of b) { if (CD[ch] === undefined) return NaN; f += CD[ch]; }
    return parseFloat(ip + '.' + (f || '0'));
  }

  const numVal = s => /\d/.test(s) ? parseFloat(s.replace(/,/g, '')) : cnNum(s);
  const cents = v => Math.round(v * 100);

  // ---------- quick text / voice ----------
  const NUM = '(\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?|\\d+(?:\\.\\d+)?|[零〇一二两三四五六七八九十百千万]+(?:点[零〇一二三四五六七八九]+)?)';
  const ONE = '([零一二三四五六七八九]|\\d)';
  const RX = {
    prefix: new RegExp('(?:rm|myr|马币|令吉)\\s*' + NUM, 'gi'),
    unit: new RegExp(NUM + '\\s*(?:块钱|块|元|蚊|令吉|ringgit|rm|myr)(?:\\s*' + ONE + '(?:\\s*(?:毛|角))?(?![\\d零一二三四五六七八九十]))?', 'gi'),
    jiao: new RegExp(NUM + '\\s*(?:毛|角)', 'g'),
    sen: new RegExp(NUM + '\\s*sen(?![a-z])', 'gi'),
    bare: /(\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?)/g,
    cn: /[零〇一二两三四五六七八九十百千万]+(?:点[零〇一二三四五六七八九]+)?/g
  };
  const MEASURE = /^\s*(?:杯|个|份|碗|件|张|次|包|瓶|罐|盒|位|人|天|晚|夜|周|公斤|斤|千克|克|kg|号|月|日|年|点|分|秒|小时|钟|岁|楼|层|样|条|只|支|双|本|片|颗|粒|间|台|部|辆|km|公里|%|折|x\b|pcs|pax|ml|l\b|g\b)/i;
  const INCOME = /(收入|工资|薪水|薪资|收到|进账|入账|到账|赚了|赚到|收红包|退款|返现|奖金|花红|佣金|salary|gaji|income|received|refund|cashback|bonus|terima)/i;
  const FILLER = /(花了|花费了?|用了|付了|付款|支付了?|消费了?|一共|总共|共计|大概|左右|差不多|今天|今日|昨天|昨日|前天|刚刚|刚才|spent|paid|today|yesterday|semalam|kelmarin)/gi;

  function scanAmounts(seg) {
    const c = [];
    const add = (i, len, v, str) => {
      if (!(v > 0) || !isFinite(v)) return;
      for (const o of c) if (i < o.i + o.len && o.i < i + len) { if (str > o.str || (str === o.str && len > o.len)) { Object.assign(o, { i, len, v, str }); } return; }
      c.push({ i, len, v, str });
    };
    let m;
    RX.prefix.lastIndex = 0;
    while ((m = RX.prefix.exec(seg))) add(m.index, m[0].length, numVal(m[1]), 3);
    RX.unit.lastIndex = 0;
    while ((m = RX.unit.exec(seg))) {
      let v = numVal(m[1]);
      if (m[2]) v += (/\d/.test(m[2]) ? +m[2] : CD[m[2]]) / 10;
      add(m.index, m[0].length, v, 3);
    }
    RX.jiao.lastIndex = 0;
    while ((m = RX.jiao.exec(seg))) add(m.index, m[0].length, numVal(m[1]) / 10, 2);
    RX.sen.lastIndex = 0;
    while ((m = RX.sen.exec(seg))) add(m.index, m[0].length, numVal(m[1]) / 100, 2);
    RX.bare.lastIndex = 0;
    while ((m = RX.bare.exec(seg))) {
      const i = m.index, j = i + m[0].length, before = seg.slice(Math.max(0, i - 2), i), after = seg.slice(j);
      if (/[\d.:\/-]$/.test(before) || /^[:\/]\d/.test(after) || /^-\d/.test(after) || /[x×*@#]\s*$/i.test(before) || MEASURE.test(after)) continue;
      add(i, m[0].length, numVal(m[1]), 1);
    }
    RX.cn.lastIndex = 0;
    while ((m = RX.cn.exec(seg))) {
      const t = m[0], after = seg.slice(m.index + t.length);
      if (/^[万百千]/.test(t) || (t.length < 2 && !/[十]/.test(t)) || MEASURE.test(after)) continue;
      add(m.index, t.length, cnNum(t), 1);
    }
    return c.sort((a, b) => a.i - b.i);
  }

  function cleanLabel(s) {
    return s.replace(FILLER, ' ')
      .replace(/^(?:[\s,，、。;；:：.\-–—]|和|跟|还有|然后|另外|以及|再|又|与|and\b)+/i, '')
      .replace(/[\s,，、。;；:：.\-–—]+$/, '')
      .replace(/(的|了|是|共|约|买了)$/, '')
      .replace(/\s{2,}/g, ' ')
      .trim();
  }

  function dayOffset(text) {
    if (/前天|kelmarin/i.test(text)) return -2;
    if (/昨天|昨日|昨晚|yesterday|semalam/i.test(text)) return -1;
    return 0;
  }

  function stamp(now, off) {
    if (!off) return now;
    const d = new Date(now); d.setDate(d.getDate() + off); d.setHours(12, 0, 0, 0);
    return d.getTime();
  }

  function looksLikeNotice(text) {
    return /(rm|myr)\s*[\-+]?\s*\d/i.test(text) && text.length > 30 &&
      /(payment|paid|transfer|debit|credit|received|card|account|akaun|successful|berjaya|transaction|transaksi|purchase|spent|charged|deducted|交易|支付|付款|转账|扣款|到账)/i.test(text);
  }

  // text -> [{amt, type, cat, note, t}]
  function parseQuick(input, now) {
    now = now || Date.now();
    const text = toHalf(input).trim();
    if (!text) return [];
    if (looksLikeNotice(text)) {
      const r = parseNotice('', text, { now });
      return r.amt ? [{ amt: r.amt, type: r.type, cat: r.cat, note: r.note, t: now, internal: !!r.internal }] : [];
    }
    const off = dayOffset(text);
    const t = stamp(now, off);
    const segs = text.split(/(?<!\d),|,(?!\d)|[，；;。\n]|然后|还有|另外|以及/).map(s => s.trim()).filter(Boolean);
    const out = [];
    for (const seg of segs) {
      const cands = scanAmounts(seg);
      if (!cands.length) {
        if (out.length && cleanLabel(seg)) { const last = out[out.length - 1]; if (!last._noteFixed) last.note = (last.note + ' ' + cleanLabel(seg)).trim(); }
        continue;
      }
      const strong = cands.filter(c => c.str >= 2);
      let picks;
      if (strong.length >= 2) picks = strong;
      else if (strong.length === 1) picks = strong;
      else {
        const labels = cands.map((c, k) => cleanLabel(seg.slice(k ? cands[k - 1].i + cands[k - 1].len : 0, c.i)));
        picks = (cands.length >= 2 && labels.every(Boolean)) ? cands
          : [cands.find(c => /\./.test(seg.substr(c.i, c.len))) || cands[cands.length - 1]];
      }
      picks.forEach((c, k) => {
        const start = k ? picks[k - 1].i + picks[k - 1].len : 0;
        let label = cleanLabel(seg.slice(start, c.i));
        if (picks.length === 1) {
          const rest = cleanLabel(seg.slice(0, c.i) + ' ' + seg.slice(c.i + c.len));
          label = rest;
        } else if (k === picks.length - 1) {
          const tail = cleanLabel(seg.slice(c.i + c.len));
          if (tail) label = (label + ' ' + tail).trim();
        }
        const ctx = label || seg;
        const type = INCOME.test(ctx) || INCOME.test(seg) && picks.length === 1 ? 'in' : 'out';
        out.push({ amt: cents(c.v), type, cat: guessCategory(ctx, type), note: label, t });
      });
    }
    return out.map(o => { delete o._noteFixed; return o; });
  }

  // ---------- bank / e-wallet notification or pasted SMS ----------
  const AMT = /(?:(?:rm|myr)\s*([\-+])?\s*|([\-+])\s*(?:rm|myr)\s*)(\d{1,3}(?:,\d{3})+(?:\.\d{1,2})?|\d+(?:\.\d{1,2})?)|(\d{1,3}(?:,\d{3})*\.\d{2})\s*(?:myr|rm)(?![a-z])/gi;
  const BAL = /(bal(?:ance)?|baki|余额|available|avail|limit|had|outstanding|minimum|min\.?\s*payment|tersedia)[\s.:=]*$/i;
  const STRONG = /(successful|successfully|berjaya|成功|debited|deducted|charged|paid|payment of|purchase|transaction|transaksi|交易|已支付|已付款|收到|credited|received|refund|transferred|has been sent|spent|you have sent|dibayar|diterima)/i;
  const PROMO = /(cashback up to|up to rm|promo|voucher|\bwin\b|\boffer|\bdeal|% off|discount|diskaun|limited time|claim now|reward|\bfree\b|percuma|优惠|抢购|限时|赢取|抽奖)/i;
  const IN_RX = /(receive|received|credited|deposit|incoming|refund|cashback|terima|diterima|dikreditkan|masuk|收到|入账|已到账|转入|退款|money in|you got)/i;
  const OUT_TO = /\b(sent|paid|transfer(?:red)?)\s+to\b/i;
  const IN_FROM = /\b(transferred|sent)\s+from\s+(?!your\b|my\b|akaun\b|account\b)/i;
  const RELOAD = /(reload|top[\s-]?up|tambah nilai|充值)/i;
  const P2P = /\b(transfer(?:red)?|sent)\s+to\b|transfer successful|duitnow transfer|fund transfer|pindahan wang|转账给|转账成功/i;
  const WALLET = /(tng|touch\s*'?n\s*'?go|e-?wallet|boost|grabpay|shopeepay|bigpay|setel)/i;
  const TELCO = /(hotlink|maxis|celcom|digi|u ?mobile|xpax|yes|unifi mobile|tonewow|redone|prepaid|\b01\d[-\s]?\d{3,4}[-\s]?\d{4}\b)/i;

  const STOP = '(?=\\s+(?:on|via|using|for|with|ref|at|pada|dengan|melalui|untuk|is|was|has|have|had|dari|from|successful|successfully|berjaya|telah|done|completed)\\b|\\s*[.,;!|()]|\\s*$)';
  const MER = [
    new RegExp('(?:\\bto|\\bat|\\bfrom|\\bkepada|\\bdaripada|\\bdi|merchant\\s*:?|payee\\s*:?|recipient\\s*:?|penerima\\s*:?)\\s+([A-Za-z0-9][A-Za-z0-9&\'@.\\-\\/ ]{1,40}?)' + STOP, 'gi'),
    new RegExp('\\bfor\\s+([A-Za-z0-9][A-Za-z0-9&\'@.\\-\\/ ]{1,40}?)' + STOP, 'gi')
  ];
  function findMerchant(s, type) {
    for (const lat of MER) {
      lat.lastIndex = 0;
      let m;
      while ((m = lat.exec(s))) {
        const v = m[1].trim().replace(/\s+(sdn\.?\s*bhd\.?|bhd\.?)$/i, '');
        if (/^(your|you|akaun|account|card|kad|ending|the|a|an|rm|myr)\b/i.test(v) || /^[\d\s-]+$/.test(v) || v.length < 2) continue;
        if (type === 'out' && /^from\b/i.test(m[0].trim())) continue;
        return v;
      }
    }
    const cn = s.match(/(?:向|给|在|于|商家[:：]?|收款方[:：]?|付款给)\s*([^\s，。,；;：:！!]{2,24})/);
    return cn ? cn[1] : '';
  }

  // Is this transfer recipient a person (vs a shop)? Only a guess; the user's 转账名单 overrides it.
  const BIZ_RX = /\b(sdn|bhd|berhad|enterprise|ent|trading|resources|services|holdings|plt|restoran|restaurant|kedai|cafe|caf[eé]|mart|store|shop|kopitiam|bakery|station|food|foods|kitchen|nasi|mee|kopi|burger|pizza|bubble|coffee|tea|bistro|catering|frozen|minimart|pharmacy|farmasi|klinik|clinic|motor|auto|car wash|laundry|dobi|salon|studio|printing|hardware|supply|supplies)\b|@|\d/i;
  const PERSON_RX = /\b(bin|binti|bt|bte|a\/l|a\/p|s\/o|d\/o)\b/i;
  const SURNAME_RX = /^(teh|tan|lim|lee|ng|ong|wong|chan|chong|chew|goh|koh|loh|yap|yeo|lau|lai|low|chia|chua|ho|sim|teo|toh|khoo|ooi|chin|chen|liew|leong|foo|tay|soh|yong|yee|kong|pang|poh|quek|cheah|choo|ang|beh|chai|chang|cheong|choong|chow|chu|eng|fong|gan|hew|hong|kam|khor|kok|kwan|kwong|lam|liang|lin|ling|loke|loo|lum|mah|mok|neo|pua|seah|siow|siew|soo|tang|tee|thong|ting|wee|woo|wu|yam|yau|yew|yip|yu|zhang|wang|liu|huang|zhao|zhou|xu|sun|ma|zhu|guo|he|lu|luo|kang|kho|kuan|leow|lew|liow|loong|ngu|phang|saw|see|tai|tham|tiong|wan|yang|yeoh|yip)\s/i;
  function looksPerson(name) {
    const n = String(name || '').trim();
    if (!n) return true;
    if (PERSON_RX.test(n)) return true;
    if (SURNAME_RX.test(n + ' ') && n.split(/\s+/).length <= 5 && !/\b(sdn|bhd|enterprise|trading|restoran|kedai|cafe|mart|store)\b/i.test(n)) return true;
    if (BIZ_RX.test(n)) return false;
    return true;
  }

  // -> {amt, type, cat, note, merchant, conf, internal, p2p} or {skip: reason}
  function parseNotice(title, body, opts) {
    opts = opts || {};
    const raw = toHalf((title ? title + '\n' : '') + (body || ''));
    const s = raw.replace(/\s+/g, ' ').trim();
    const low = s.toLowerCase();
    if (!s) return { skip: '空内容' };
    if (/\b(otp|tac)\b|verification code|验证码|kod pengesahan|do not share|jangan kongsi/i.test(low)) return { skip: '验证码' };
    if (/unsuccessful|failed|declined|tidak berjaya|gagal|失败|rejected|dibatalkan/i.test(low)) return { skip: '交易失败' };
    if (/\brequest(?:ed|s)?\b.*\b(rm|myr)|meminta|向你请求|请求付款/i.test(low)) return { skip: '收款请求' };
    let m, pick = null, sign = '';
    AMT.lastIndex = 0;
    while ((m = AMT.exec(s))) {
      const val = parseFloat((m[3] || m[4]).replace(/,/g, ''));
      if (!(val > 0)) continue;
      if (BAL.test(s.slice(Math.max(0, m.index - 28), m.index))) continue;
      pick = val; sign = m[1] || m[2] || ''; break;
    }
    if (pick == null) return { skip: '没有金额' };
    const strong = STRONG.test(low);
    if (PROMO.test(low) && !strong) return { skip: '像是促销通知' };
    let type = sign === '+' ? 'in' : sign === '-' ? 'out' : ((IN_RX.test(low) || IN_FROM.test(low)) && !OUT_TO.test(low) ? 'in' : 'out');
    const app = String(opts.app || '');
    const internal = RELOAD.test(low) && (WALLET.test(low) || WALLET.test(app)) && !TELCO.test(low);
    const merchant = findMerchant(s, type);
    // the shop name decides first; words like "DuitNow" in the notice only count when the name says nothing
    let cat = guessCategory(merchant, type);
    if (/^other/.test(cat)) cat = guessCategory(merchant + ' ' + low, type);
    if (internal) cat = type === 'in' ? 'transfer_in' : 'transfer';
    // A transfer to someone: a person stays 转账 even if the name looks like a keyword (TEH…);
    // a stall or shop that takes money by transfer (NASI LEMAK…, …ENTERPRISE) is guessed from its name.
    const p2p = !internal && P2P.test(low);
    if (p2p && type === 'out') cat = looksPerson(merchant) ? 'transfer' : guessCategory(merchant, type);
    const note = merchant || (internal ? '钱包充值' : (title || '').trim().slice(0, 30));
    return { amt: cents(pick), type, cat, note, merchant, conf: strong ? 'high' : 'low', internal, p2p };
  }


  // ---------- on-device OCR (ML Kit lines with boxes) ----------
  const MON = { jan: 1, feb: 2, mar: 3, apr: 4, may: 5, mei: 5, jun: 6, jul: 7, aug: 8, ogos: 8, sep: 9, oct: 10, okt: 10, nov: 11, dec: 12, dis: 12 };
  const ymdStr = d => d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  function findDate(s, now) {
    const y0 = new Date(now).getFullYear();
    let m, d = null;
    if ((m = s.match(/(20\d{2})\s*[\/\-.年]\s*(\d{1,2})\s*[\/\-.月]\s*(\d{1,2})/))) d = [+m[1], +m[2], +m[3]];
    else if ((m = s.match(/(?<!\d)(\d{1,2})[\/\-.](\d{1,2})[\/\-.](20\d{2}|\d{2})(?!\d)/))) { let y = +m[3]; if (y < 100) y += 2000; d = [y, +m[2], +m[1]]; }
    else if ((m = s.match(/(?<!\d)(\d{1,2})\s*(jan|feb|mar|apr|may|mei|jun|jul|aug|ogos|sep|oct|okt|nov|dec|dis)[a-z]*\.?,?\s*(20\d{2})?(?![a-z])/i))) d = [m[3] ? +m[3] : y0, MON[m[2].toLowerCase()], +m[1]];
    else if ((m = s.match(/(\d{1,2})\s*月\s*(\d{1,2})\s*日/))) d = [y0, +m[1], +m[2]];
    if (d && d[1] >= 1 && d[1] <= 12 && d[2] >= 1 && d[2] <= 31) return d[0] + '-' + String(d[1]).padStart(2, '0') + '-' + String(d[2]).padStart(2, '0');
    if (/\b(today|hari ini)\b|今天/i.test(s)) return ymdStr(new Date(now));
    if (/\b(yesterday|semalam)\b|昨天/i.test(s)) return ymdStr(new Date(now - 864e5));
    return null;
  }
  function findTime(s) {
    let m = s.match(/(?<![\d:])([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?\s*(am|pm)?(?![\d])/i) || s.match(/(?<![\d.])(1[0-2]|0?\d)\.([0-5]\d)\s*(am|pm)/i);
    if (!m) return null;
    let h = +m[1]; const ap = (m[3] || '').toLowerCase();
    if (ap === 'pm' && h < 12) h += 12; if (ap === 'am' && h === 12) h = 0;
    return String(h).padStart(2, '0') + ':' + m[2];
  }
  function moneyIn(text) {
    const out = [], re = /([\-+−]\s?)?(rm|myr)?\s?([\-+−]\s?)?(\d{1,3}(?:,\d{3})+(?:\.\d{2})?|\d+(?:[.,]\d{2})?)/gi;
    let m;
    while ((m = re.exec(text))) {
      const start = m.index, end = start + m[0].length, num = m[4], prev = text[start - 1] || '', next = text.slice(end, end + 2);
      if (/^\d/.test(m[0]) && /[\d.\/:]/.test(prev)) continue;
      if (/^[\d\/:%]|^[.,]\d/.test(next) || /^\s?(am|pm)\b/i.test(text.slice(end, end + 4))) continue;
      const dec = /[.,]\d{2}$/.test(num) && !/^\d{1,3}(,\d{3})+$/.test(num), rm = !!m[2];
      if (!dec && !rm) continue;
      const v = (/,\d{2}$/.test(num) && !/[.]/.test(num) && !/,\d{3}/.test(num)) ? parseFloat(num.replace(',', '.')) : parseFloat(num.replace(/,/g, ''));
      if (!(v > 0) || v > 1e6) continue;
      let sg = (m[1] || m[3] || '').trim();
      const crdr = /^\s?(cr|dr)\b/i.exec(text.slice(end, end + 4));
      if (!sg && crdr) sg = crdr[1].toLowerCase() === 'cr' ? '+' : '-';
      out.push({ i: start, len: m[0].length + (crdr ? crdr[0].length : 0), raw: m[0], v, sign: sg ? (sg === '+' ? '+' : '-') : '', rm });
    }
    return out;
  }
  function cleanOcr(s) {
    return String(s || '')
      .replace(/([\-+−]\s?)?(rm|myr)\s?[\-+−]?\s?[\d,]+(\.\d{2})?/gi, ' ')
      .replace(/(?<!\d)\d{1,2}[\/\-.]\d{1,2}[\/\-.]\d{2,4}(?!\d)/g, ' ')
      .replace(/(?<!\d)\d{1,2}:\d{2}(:\d{2})?\s*(am|pm)?/gi, ' ')
      .replace(/[|•·>›<‹»«]+/g, ' ').replace(/\s{2,}/g, ' ')
      .replace(/^[\-:：,.\s]+|[\-:：,.\s]+$/g, '').trim();
  }
  const letters = s => String(s || '').replace(/[^A-Za-z一-鿿]/g, '').length;
  function ocrRows(lines) {
    const L = (lines || []).filter(x => x && x.text != null && String(x.text).trim()).map(x => ({ text: toHalf(String(x.text)).trim(), l: +x.l || 0, t: +x.t, b: +x.b }));
    if (!L.length) return [];
    if (!L.every(x => x.b > x.t)) return L.map((x, i) => ({ text: x.text, h: 1, y: i }));
    L.sort((a, b) => (a.t + a.b) - (b.t + b.b));
    const rows = [];
    for (const x of L) {
      const cy = (x.t + x.b) / 2, h = x.b - x.t, row = rows[rows.length - 1];
      if (row && Math.abs(cy - row.cy) < Math.min(h, row.h) * 0.55) { row.items.push(x); row.h = Math.max(row.h, h); }
      else rows.push({ cy, h, items: [x] });
    }
    return rows.map(r => ({ text: r.items.sort((a, b) => a.l - b.l).map(i => i.text).join('  '), h: r.h, y: r.cy }));
  }
  const TOT = /grand\s*total|\btotal\b|jumlah|amount\s*(paid|due|payable)?|net\s*total|\bnett\b|合计|总计|总额|实付|应付|you paid|\bpaid\b|payment|bayaran|amaun/i;
  const SUB = /sub\s*-?\s*total/i;
  const NEG = /change|baki|cash|tunai|tender|rounding|\bround|adj|\btax\b|sst|gst|service|discount|diskaun|saving|\bqty\b|price|harga|unit|balance|points|mata|avail|limit|@/i;
  const MLABEL = /(?:merchant(?:\s*name)?|pay(?:ment)?\s*to|paid\s*to|transfer(?:red)?\s*to|recipient(?:\s*name)?|receiver|商家|收款方|收款人|penerima|bayar kepada|kepada)\s*[:：]?\s*(.*)$/i;
  const MSKIP = /(receipt|invoice|\btax\b|resit|cashier|\btel\b|phone|fax|no[.:#]|\breg\b|date|time|welcome|selamat|thank|terima kasih|www|http|@|\d{5,}|jalan|\bjln\b|taman|\blot\s|transaction|details|successful|berjaya)/i;

  // {lines:[{text,l,t,r,b}]} -> {kind, items:[{amount,type,merchant,note,category,date,time,internal}]}
  function parseReceipt(ocr, now) {
    now = now || Date.now();
    const rows = ocrRows(ocr && ocr.lines);
    if (!rows.length) return { kind: 'other', items: [] };
    const all = rows.map(r => r.text).join('\n'), low = all.toLowerCase();
    const kind = /touch\s*'?n\s*'?go|tng\s*e-?wallet|\btngd?\b|transfer to wallet|\+\d+\s*points/i.test(all) ? 'tng' : /maybank|\bmae\b|cimb|public\s*bank|\brhb\b|hong\s*leong|ambank|bank islam|\bbsn\b|\buob\b|ocbc|hsbc|gxbank|duitnow/i.test(all) ? 'bank' : 'receipt';
    const hs = rows.map(r => r.h).sort((a, b) => a - b), medH = hs[Math.floor(hs.length / 2)] || 1;
    const cands = [];
    rows.forEach((r, ri) => { for (const a of moneyIn(r.text)) cands.push(Object.assign({ ri }, a)); });
    if (!cands.length) return { kind, items: [] };
    const signed = cands.filter(c => c.sign);
    // A history list (TNG / bank app): several signed amounts, or several "RM x.xx" rows with no TOTAL line.
    const rmRows = new Set(cands.filter(c => c.rm).map(c => c.ri));
    const looksList = signed.length >= 2 || (rmRows.size >= 3 && !rows.some(r => /grand\s*total|\btotal\b|jumlah|合计|总计|总额|实付|应付/i.test(r.text)));
    if (looksList) {
      const picks = signed.length >= 2 ? signed : cands.filter(c => c.rm).filter((c, i, a) => a.findIndex(x => x.ri === c.ri) === i);
      const items = picks.map(c => {
        const r = rows[c.ri], up = rows[c.ri - 1], dn = rows[c.ri + 1];
        let label = cleanOcr(r.text.slice(0, c.i) + ' ' + r.text.slice(c.i + c.len));
        if (letters(label) < 3 && up && !moneyIn(up.text).length) label = cleanOcr(up.text);
        const near = [r.text, dn ? dn.text : '', up ? up.text : ''];
        let date = null;
        for (const t of near) if ((date = findDate(t, now))) break;
        if (!date) for (let k = c.ri - 1; k >= 0 && k >= c.ri - 10; k--) if ((date = findDate(rows[k].text, now))) break;
        let time = null;
        for (const t of near) if ((time = findTime(t))) break;
        const type = c.sign === '+' || (!c.sign && IN_RX.test(label) && !OUT_TO.test(label)) ? 'in' : 'out', internal = RELOAD.test(label) && !TELCO.test(label);
        return { amount: c.v, type, merchant: label.slice(0, 50), note: '', category: internal ? (type === 'in' ? 'transfer_in' : 'transfer') : guessCategory(label, type), date, time, internal };
      });
      return { kind, items };
    }
    let best = null;
    for (const c of cands) {
      const r = rows[c.ri];
      let label = r.text.slice(0, c.i) + ' ' + r.text.slice(c.i + c.len);
      if (letters(label) < 3 && c.ri > 0) label = rows[c.ri - 1].text + ' ' + label;
      let s = 0;
      if (SUB.test(label)) s += 3; else if (/grand\s*total/i.test(label)) s += 12; else if (TOT.test(label)) s += 10;
      if (NEG.test(label)) s -= 8;
      if (c.rm) s += 2;
      if (c.sign === '-') s += 6;
      if (r.h >= medH * 1.6) s += 5;
      c.s = s;
      if (!best || s > best.s || (s === best.s && c.v > best.v)) best = c;
    }
    let merchant = '';
    for (let k = 0; k < rows.length && !merchant; k++) {
      const m = rows[k].text.match(MLABEL);
      if (m) merchant = cleanOcr(m[1]) || (rows[k + 1] ? cleanOcr(rows[k + 1].text) : '');
    }
    if (!merchant) for (let k = 0; k < Math.min(6, rows.length); k++) {
      const t = rows[k].text;
      if (MSKIP.test(t) || moneyIn(t).length || letters(t) < 3) continue;
      merchant = cleanOcr(t); break;
    }
    const br = rows[best.ri].text + ' ' + (rows[best.ri - 1] ? rows[best.ri - 1].text : '');
    const type = best.sign === '+' || (kind !== 'receipt' && /receive|terima|收到|credited|refund|cash\s?in|duitnow\s*(in|from)/i.test(br)) ? 'in' : 'out';
    const internal = RELOAD.test(low) && (kind === 'tng' || WALLET.test(low)) && !TELCO.test(low);
    let category = guessCategory(merchant, type);
    if (/^other/.test(category)) category = guessCategory(low, type);
    if (internal) category = type === 'in' ? 'transfer_in' : 'transfer';
    return { kind, items: [{ amount: best.v, type, merchant: merchant.slice(0, 50), note: '', category, date: findDate(all, now), time: findTime(all), internal }] };
  }

  const fmt = c => (c / 100).toLocaleString('en-MY', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

  const api = { OUT, IN, CAT, guessCategory, cnNum, parseQuick, parseNotice, parseReceipt, scanAmounts, moneyIn, fmt, toHalf };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.RMParse = api;
})(typeof window !== 'undefined' ? window : globalThis);
