const DEFAULT_ERROR = '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.';

const form = document.getElementById('verify-form');
const button = document.getElementById('verify-button');
const message = document.getElementById('message');
const result = document.getElementById('result');
const nextLink = document.getElementById('next-link');
const tagLink = document.getElementById('tag-link');
const registeredNotice = document.getElementById('registered-notice');

// 탑승권 확인 화면에 들어오면 이전 승객의 저장값을 지운다 (common.js)
clearBagdrop();
clearBaggageTag();

form.addEventListener('submit', async (event) => {
    event.preventDefault(); // 페이지가 새로고침되지 않게 한다
    hideMessage();
    result.hidden = true;
    // 다시 확인하면 이전 결과를 지우고 '다음'과 '태그 보기'를 숨긴다. 확인에 실패하면 이 상태 그대로 남는다
    clearBagdrop();
    clearBaggageTag();
    nextLink.hidden = true;
    tagLink.hidden = true;
    registeredNotice.textContent = '';
    button.disabled = true; // 응답을 기다리는 동안 두 번 누르지 못하게 한다

    try {
        const response = await fetch('/api/bagdrop/boarding-passes/verify', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                boardingPassNo: document.getElementById('boarding-pass-no').value
            })
        });
        const body = await response.json();
        if (response.ok) {
            showBoardingPass(body);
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

function showBoardingPass(pass) {
    setText('result-name', pass.lastName + ' ' + pass.firstName);
    setText('result-flight-no', pass.flightNo);
    setText('result-route', pass.depAirport + ' → ' + pass.arrAirport);
    setText('result-dep-time', formatDateTime(pass.depTime)); // common.js
    setText('result-seat', pass.seatNo);
    result.hidden = false;

    // 이미 수하물을 등록한 탑승권이면 무게 입력으로 가지 않고 태그 화면에서 태그 번호를 보여 준다.
    // 확인 응답에는 무게와 허용량이 없으므로 태그 화면은 그 두 값을 빼고 보여 준다
    if (pass.tagNo) {
        saveBaggageTag({
            tagNo: pass.tagNo,
            lastName: pass.lastName,
            firstName: pass.firstName,
            flightNo: pass.flightNo,
            depAirport: pass.depAirport,
            arrAirport: pass.arrAirport
        });
        registeredNotice.textContent = '이미 수하물을 등록한 탑승권입니다';
        tagLink.hidden = false;
        return;
    }

    // 무게 화면(표시·등록 요청)에 쓰는 값만 저장한다
    saveBagdrop({
        boardingPassNo: pass.boardingPassNo,
        lastName: pass.lastName,
        firstName: pass.firstName,
        flightNo: pass.flightNo,
        depAirport: pass.depAirport,
        arrAirport: pass.arrAirport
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
