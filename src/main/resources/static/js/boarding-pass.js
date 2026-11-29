const DEFAULT_ERROR = '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.';

const message = document.getElementById('message');

// 확정 화면이 저장한 탑승권 번호 (common.js). 번호로 이름이 조회되므로 주소에 넣지 않는다
const boardingPassNo = loadBoardingPassNo();

if (boardingPassNo === null) {
    // replace: 이 화면이 방문 기록에 남지 않게 한다
    location.replace('/checkin/lookup.html');
} else {
    loadBoardingPass();
}

async function loadBoardingPass() {
    try {
        const response = await fetch('/api/checkin/boarding-passes/' + encodeURIComponent(boardingPassNo));
        const body = await response.json();
        if (response.ok) {
            showBoardingPass(body);
        } else {
            showMessage(body.message || DEFAULT_ERROR);
        }
    } catch (error) {
        // 서버에 연결할 수 없거나 응답이 JSON이 아닌 경우
        showMessage(DEFAULT_ERROR);
    }
}

function showBoardingPass(pass) {
    setText('pass-name', pass.lastName + ' ' + pass.firstName);
    setText('pass-route', pass.depAirport + ' → ' + pass.arrAirport);
    setText('pass-flight-no', pass.flightNo);
    setText('pass-dep-time', formatDateTime(pass.depTime)); // common.js
    setText('pass-seat', pass.seatNo);
    setText('pass-gate', pass.gate);
    setText('pass-boarding-time', formatDateTime(pass.boardingTime));
    setText('pass-no', pass.boardingPassNo);
    drawQr(pass.boardingPassNo);
    document.getElementById('pass-columns').hidden = false;
}

// QR 라이브러리를 불러오지 못하면(CDN 장애, SRI 불일치) QR 칸만 안내 문구로 바꾸고 탑승권 번호는 그대로 보여 준다
function drawQr(text) {
    const qrBox = document.getElementById('qr');
    if (typeof qrcode !== 'function') {
        qrBox.hidden = true;
        document.getElementById('qr-guide').hidden = true;
        document.getElementById('qr-fallback').hidden = false;
        return;
    }
    const qr = qrcode(0, 'M'); // 0: 크기 자동, M: 오류 복원 15%
    qr.addData(text);
    qr.make();
    // 라이브러리가 만든 SVG 문자열을 넣는다. 번호 글자는 SVG에 들어가지 않고 칸 모양(path)만 그려진다
    qrBox.innerHTML = qr.createSvgTag({ cellSize: 4, margin: 0, scalable: true });
    // 화면 낭독기는 바깥 칸의 이름("탑승권 QR 코드")만 읽게 한다
    qrBox.querySelector('svg').setAttribute('aria-hidden', 'true');
}

// innerHTML 대신 textContent를 사용해 값이 HTML로 실행되지 않게 한다
function setText(id, text) {
    document.getElementById(id).textContent = text;
}

function showMessage(text) {
    message.textContent = text;
    message.hidden = false;
}
