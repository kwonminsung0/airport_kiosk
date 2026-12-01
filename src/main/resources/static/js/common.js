// 여러 화면이 함께 쓰는 함수

// 서버가 보내는 시각("2026-11-27T05:44:00")을 "11월 27일 05:44"로 바꾼다.
// 서버의 체크인 시간 안내 문구(M월 d일 HH:mm)와 같은 형식이다.
// new Date()로 바꾸지 않고 글자를 잘라 쓴다. 서버 시각은 출발 공항 현지 시각이라 바꿀 필요가 없고,
// Date로 바꾸면 서머타임이나 UTC 함수에서 시각이 달라질 수 있다
function formatDateTime(isoText) {
    const [date, time] = isoText.split('T');
    const [, month, day] = date.split('-');
    return Number(month) + '월 ' + Number(day) + '일 ' + time.slice(0, 5);
}

// 셀프 체크인 화면 사이에 넘기는 값 (sessionStorage의 키 하나에 JSON으로 저장)
// 키오스크는 여러 승객이 함께 쓰므로 처음으로를 누를 때, 조회 화면에 들어올 때, 체크인이 끝날 때 지운다
const CHECKIN_KEY = 'checkin';

function saveCheckin(data) {
    sessionStorage.setItem(CHECKIN_KEY, JSON.stringify(data));
}

// 저장값이 없으면 null
function loadCheckin() {
    const text = sessionStorage.getItem(CHECKIN_KEY);
    return text ? JSON.parse(text) : null;
}

function clearCheckin() {
    sessionStorage.removeItem(CHECKIN_KEY);
}

// 체크인이 끝난 뒤 탑승권 화면이 조회할 탑승권 번호 (예약 저장값과 다른 키)
// 탑승권 번호로 이름이 조회되므로 주소에 넣지 않고, 처음으로를 누를 때와 조회 화면에 들어올 때 지운다
const BOARDING_PASS_KEY = 'boardingPassNo';

function saveBoardingPassNo(boardingPassNo) {
    sessionStorage.setItem(BOARDING_PASS_KEY, boardingPassNo);
}

// 저장값이 없으면 null
function loadBoardingPassNo() {
    return sessionStorage.getItem(BOARDING_PASS_KEY);
}

function clearBoardingPassNo() {
    sessionStorage.removeItem(BOARDING_PASS_KEY);
}

// 확정 화면에서 좌석이 먼저 배정됐을 때(409) 좌석 화면에 한 번만 보여 줄 서버 문구
// 좌석 화면이 읽자마자 지워서, 새로 고침하거나 다시 들어오면 보이지 않는다
const SEAT_NOTICE_KEY = 'seatNotice';

function saveSeatNotice(text) {
    sessionStorage.setItem(SEAT_NOTICE_KEY, text);
}

// 읽고 바로 지운다. 없으면 null
function takeSeatNotice() {
    const text = sessionStorage.getItem(SEAT_NOTICE_KEY);
    sessionStorage.removeItem(SEAT_NOTICE_KEY);
    return text;
}

// 확정 화면에서 이미 체크인한 예약이었을 때(409) 조회 화면에 한 번만 보여 줄 문구
// 조회 화면이 읽자마자 지워서, 새로 고침하거나 다시 들어오면 보이지 않는다
const LOOKUP_NOTICE_KEY = 'lookupNotice';

function saveLookupNotice(text) {
    sessionStorage.setItem(LOOKUP_NOTICE_KEY, text);
}

// 읽고 바로 지운다. 없으면 null
function takeLookupNotice() {
    const text = sessionStorage.getItem(LOOKUP_NOTICE_KEY);
    sessionStorage.removeItem(LOOKUP_NOTICE_KEY);
    return text;
}

// 셀프 백드랍 화면 사이에 넘기는 값 (탑승권 확인 → 무게 입력. sessionStorage의 키 하나에 JSON으로 저장)
// 탑승권 번호로 이름이 조회되므로 주소에 넣지 않고, 처음으로를 누를 때, 탑승권 확인 화면에 들어올 때, 수하물 등록이 끝날 때 지운다
const BAGDROP_KEY = 'bagdrop';

function saveBagdrop(data) {
    sessionStorage.setItem(BAGDROP_KEY, JSON.stringify(data));
}

// 저장값이 없으면 null
function loadBagdrop() {
    const text = sessionStorage.getItem(BAGDROP_KEY);
    return text ? JSON.parse(text) : null;
}

function clearBagdrop() {
    sessionStorage.removeItem(BAGDROP_KEY);
}

// 수하물 태그 화면이 보여 줄 값 (등록 성공 또는 이미 등록한 탑승권. 백드랍 저장값과 다른 키)
// 처음으로를 누를 때와 탑승권 확인 화면에 들어올 때 지운다
const BAGGAGE_TAG_KEY = 'baggageTag';

function saveBaggageTag(data) {
    sessionStorage.setItem(BAGGAGE_TAG_KEY, JSON.stringify(data));
}

// 저장값이 없으면 null
function loadBaggageTag() {
    const text = sessionStorage.getItem(BAGGAGE_TAG_KEY);
    return text ? JSON.parse(text) : null;
}

function clearBaggageTag() {
    sessionStorage.removeItem(BAGGAGE_TAG_KEY);
}

// 하단 띠의 '처음으로'(data-home)를 누르면 저장값을 모두 지운 뒤 시작 화면으로 간다
document.querySelectorAll('[data-home]').forEach((link) => {
    link.addEventListener('click', () => {
        clearCheckin();
        clearBoardingPassNo();
        clearBagdrop();
        clearBaggageTag();
    });
});

// 브라우저는 떠난 화면을 JS 상태까지 얼려 두었다가(bfcache) 뒤로 가기에 그대로 되살린다.
// 되살아난 화면은 위의 저장값 확인과 삭제가 다시 돌지 않아 이전 승객의 이름이 보이므로, 새로 불러와 처음부터 다시 확인하게 한다
window.addEventListener('pageshow', (event) => {
    if (event.persisted) {
        location.reload();
    }
});
