const DEFAULT_ERROR = '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.';

const form = document.getElementById('lookup-form');
const button = document.getElementById('lookup-button');
const message = document.getElementById('message');
const result = document.getElementById('result');
const nextLink = document.getElementById('next-link');
const boardingPassLink = document.getElementById('boarding-pass-link');
const checkedInNotice = document.getElementById('checked-in-notice');

// 확정 화면에서 이미 체크인한 예약이라 돌아왔으면 그 안내를 한 번 보여 준다 (common.js)
const lookupNotice = takeLookupNotice();
if (lookupNotice !== null) {
    showMessage(lookupNotice);
}

// 조회 화면에 들어오면 이전 승객의 저장값을 지운다 (common.js)
clearCheckin();
clearIssuedPass();

form.addEventListener('submit', async (event) => {
    event.preventDefault(); // 페이지가 새로고침되지 않게 한다
    hideMessage();
    result.hidden = true;
    // 다시 조회하면 이전 조회 결과를 지우고 '다음'과 '탑승권 보기'를 숨긴다. 조회에 실패하면 이 상태 그대로 남는다
    clearCheckin();
    clearIssuedPass();
    nextLink.hidden = true;
    boardingPassLink.hidden = true;
    checkedInNotice.textContent = '';
    button.disabled = true; // 응답을 기다리는 동안 두 번 누르지 못하게 한다

    try {
        const response = await fetch('/api/checkin/reservations/lookup', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                pnr: document.getElementById('pnr').value,
                lastName: document.getElementById('last-name').value
            })
        });
        const body = await response.json();
        if (response.ok) {
            showReservation(body);
        } else {
            showMessage(body.message || DEFAULT_ERROR);
        }
    } catch (error) {
        // 서버에 연결할 수 없거나 응답이 JSON이 아닌 경우
        showMessage(DEFAULT_ERROR);
    } finally {
        button.disabled = false;
    }
});

function showReservation(reservation) {
    setText('result-pnr', reservation.pnr);
    setText('result-name', reservation.lastName + ' ' + reservation.firstName);
    setText('result-flight-no', reservation.flightNo);
    setText('result-route', reservation.depAirport + ' → ' + reservation.arrAirport);
    setText('result-dep-time', formatDateTime(reservation.depTime)); // common.js
    setText('result-gate', reservation.gate);
    showFlightStatus('result-flight-status', reservation.flightStatus); // common.js
    result.hidden = false;

    // 이미 체크인한 예약이면 좌석 선택으로 가지 않고 발급된 탑승권을 보여 준다.
    // 탑승권 화면은 번호와 운항 상태만 쓰므로 예약 저장값은 만들지 않는다
    if (reservation.checkedIn) {
        saveIssuedPass(reservation.boardingPassNo, reservation.flightStatus);
        // 이미 체크인했으면 결항이어도 오류(422)가 아니라 상태로 온다. 다음에 할 일을 함께 안내한다
        checkedInNotice.textContent = flightStatusCode(reservation.flightStatus) === 'CANCELLED'
            ? '이미 체크인한 예약입니다. 항공사 카운터로 문의해 주세요.'
            : '이미 체크인한 예약입니다';
        boardingPassLink.hidden = false;
        return;
    }

    // 좌석 화면(표시·좌석 조회)과 4단계 체크인 요청에 쓰는 값만 저장한다
    saveCheckin({
        pnr: reservation.pnr,
        lastName: reservation.lastName,
        firstName: reservation.firstName,
        flightId: reservation.flightId,
        flightNo: reservation.flightNo,
        depAirport: reservation.depAirport,
        arrAirport: reservation.arrAirport,
        depTime: reservation.depTime,
        flightStatus: reservation.flightStatus
    });
    nextLink.hidden = false;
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
