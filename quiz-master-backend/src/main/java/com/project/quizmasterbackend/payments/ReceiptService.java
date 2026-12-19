package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.pdf.ReceiptPdf;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.ResultCardService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/** Builds the receipt PDF of a payment on demand (never stored): for the download endpoint and for the email attachment at send time. */
@Service
public class ReceiptService {

    private final PaymentRepository payments;
    private final QuizRepository quizzes;
    private final UserRepository users;
    private final SellerNames sellerNames;

    public ReceiptService(PaymentRepository payments, QuizRepository quizzes, UserRepository users, SellerNames sellerNames) {
        this.payments = payments;
        this.quizzes = quizzes;
        this.users = users;
        this.sellerNames = sellerNames;
    }

    /** The receipt of the caller's own payment (or any payment for an admin); another person's payment is a 404. */
    @Transactional(readOnly = true)
    public ResultCardService.Pdf pdf(String ref, long viewerUserId, boolean admin) {
        Payment p = payments.findByPublicRef(ref).orElseThrow(() -> new NotFoundException("Payment", ref));
        if (!admin && p.getUserId() != viewerUserId) throw new NotFoundException("Payment", ref);
        if (!p.getStatus().received()) {
            throw new ApiException(HttpStatus.CONFLICT, "RECEIPT_NOT_AVAILABLE", "A receipt exists once the payment has been received.");
        }
        return build(p);
    }

    /** For the email attachment: empty when the payment is gone or was never received. */
    @Transactional(readOnly = true)
    public Optional<ResultCardService.Pdf> pdfForEmail(long paymentId) {
        return payments.findById(paymentId).filter(p -> p.getStatus().received()).map(this::build);
    }

    private ResultCardService.Pdf build(Payment p) {
        Quiz quiz = quizzes.findById(p.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", p.getQuizId()));
        User buyer = users.findById(p.getUserId()).orElseThrow(() -> new NotFoundException("User", p.getUserId()));
        byte[] bytes = ReceiptPdf.render(new ReceiptPdf.Receipt(p.getPublicRef(), p.getPaidAt(), CommissionService.displayName(buyer), buyer.getEmail(),
                quiz.getTitle(), sellerNames.nameFor(quiz, p.getSellerUserId()), p.getAmountPaise(), p.getCurrency(), p.getRefundedPaise(),
                p.getStatus().name(), p.getGateway() == GatewayType.DEMO));
        return new ResultCardService.Pdf(bytes, "receipt-" + p.getPublicRef() + ".pdf");
    }
}
