const DEFAULT_ERROR = '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.';

const message = document.getElementById('message');
const checkinButton = document.getElementById('checkin-button');
const repickLink = document.getElementById('repick-link');
const homeLink = document.querySelector('[data-home]');
const confirmGuide = document.getElementById('confirm-guide');

// 조회·좌석 화면에서 저장한 값 (common.js)
const checkin = loadCheckin();

// 저장값 없이 바로 들어오면 조회부터, 좌석을 고르지 않았으면 좌석 화면으로 보낸다
// replace: 이 화면이 방문 기록에 남지 않게 한다
if (checkin === null) {
    location.replace('/checkin/lookup.html');
} else if (!checkin.seatId) {
    location.replace('/checkin/seat.html');
} else {
    showConfirmation();
}

function showConfirmation() {
    setText('confirm-seat-no', checkin.seatNo);
    setText('confirm-seat-kind', checkin.seatKind + ' 좌석');
    setText('confirm-pnr', checkin.pnr);
    setText('confirm-name', checkin.lastName + ' ' + checkin.firstName);
    setText('confirm-flight-no', checkin.flightNo);
    setText('confirm-route', checkin.depAirport + ' → ' + checkin.arrAirport);
    setText('confirm-dep-time', formatDateTime(checkin.depTime)); // common.js
    showFlightStatus('confirm-flight-status', checkin.flightStatus); // common.js
}

// 서버는 저장값을 믿지 않고 예약번호·성으로 항공사에 다시 확인한 뒤 체크인한다 (항공편은 항공사 응답의 값)
checkinButton.addEventListener('click', async () => {
    hideMessage();
    setWaiting(true); // 응답을 기다리는 동안 두 번 누르거나 다른 좌석으로 가지 못하게 한다

    try {
        const response = await fetch('/api/checkin', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ pnr: checkin.pnr, lastName: checkin.lastName, seatId: checkin.seatId })
        });
        const body = await response.json();
        if (response.ok) {
            // 체크인이 끝나면 예약 저장값은 지우고 탑승권 번호와 운항 상태만 남긴다 (common.js)
            clearCheckin();
            saveIssuedPass(body.boardingPassNo, body.flightStatus);
            // replace: 이 화면을 방문 기록에서 빼서, 뒤로 가기로 돌아와 체크인하기를 다시 누를 수 없게 한다
            location.replace('/checkin/boarding-pass.html');
            return;
        }
        // 고른 사이에 다른 승객이 먼저 체크인한 좌석이면, 고른 좌석을 지우고 좌석 화면에서 배치를 다시 불러오게 한다
        // 서버 문구는 좌석 화면 하단 띠의 안내 자리에 한 번만 보여 준다 (common.js, seat.js)
        if (response.status === 409 && body.code === 'SEAT_ALREADY_TAKEN') {
            delete checkin.seatId;
            delete checkin.seatNo;
            delete checkin.seatKind;
            saveCheckin(checkin);
            saveSeatNotice(body.message);
            location.replace('/checkin/seat.html');
            return;
        }
        // 조회한 뒤 다른 곳에서 먼저 체크인한 예약이면, 조회 화면에서 다시 조회해 탑승권을 보게 한다
        // 서버 문구는 바꾸지 않고 다음 행동 안내만 덧붙인다. 예약 저장값은 조회 화면이 들어올 때 지운다
        if (response.status === 409 && body.code === 'ALREADY_CHECKED_IN') {
            saveLookupNotice(body.message + ' 예약번호와 성을 다시 입력하면 탑승권을 볼 수 있습니다.');
            location.replace('/checkin/lookup.html');
            return;
        }
        // 조회한 뒤 결항됐으면 다시 눌러도 같은 결과이므로 저장값을 지우고 '처음으로'만 남긴다
        // 예약 정보의 운항 상태는 조회할 때의 값이라, 오류 문구와 어긋나지 않게 결항으로 바꾼다
        if (response.status === 422 && body.code === 'FLIGHT_CANCELLED') {
            clearCheckin();
            showFlightStatus('confirm-flight-status', { status: 'CANCELLED', changedTime: null });
            showMessage(body.message);
            setWaiting(false);
            checkinButton.hidden = true;
            repickLink.hidden = true;
            confirmGuide.hidden = true;
            return;
        }
        showMessage(body.message || DEFAULT_ERROR);
    } catch (error) {
        // 서버에 연결할 수 없거나 응답이 JSON이 아닌 경우
        showMessage(DEFAULT_ERROR);
    }
    setWaiting(false);
});

function setWaiting(waiting) {
    checkinButton.disabled = waiting;
    checkinButton.textContent = waiting ? '체크인 중…' : '체크인하기';
    // 링크는 disabled가 없어서, 기다리는 동안 숨겨 누르지 못하게 한다.
    // 요청 중에 화면을 떠나면 서버에서는 체크인이 끝나도 이 화면의 성공 처리(탑승권 번호 저장)가 실행되지 않는다
    repickLink.hidden = waiting;
    homeLink.hidden = waiting;
}

// innerHTML 대신 textContent를 사용해 값이 HTML로 실행되지 않게 한다
function setText(id, text) {
    document.getElementById(id).textContent = text;
}

function showMessage(text) {
    message.textContent = text;
    message.hidden = false;
}

function hideMessage() {
    message.textContent = '';
    message.hidden = true;
}
