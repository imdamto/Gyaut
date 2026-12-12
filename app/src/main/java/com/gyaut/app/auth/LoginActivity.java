package com.gyaut.app.auth;

import android.content.Intent;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.util.Log;
import android.util.Patterns;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.firestore.FirebaseFirestore;
import com.gyaut.app.R;
import com.gyaut.app.common.FirestorePaths;
import com.gyaut.app.common.Texts;
import com.gyaut.app.common.UserRole;
import com.gyaut.app.common.WindowInsetsHelper;
import com.gyaut.app.course.CourseListActivity;
import com.gyaut.app.databinding.ActivityLoginBinding;
import com.gyaut.app.databinding.DialogSelectRoleBinding;

import java.util.HashMap;
import java.util.Map;

public class LoginActivity extends AppCompatActivity {

    private ActivityLoginBinding binding;
    private FirebaseAuth auth;
    private FirebaseFirestore db;
    private CredentialManager credentialManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        WindowInsetsHelper.applyTo(binding.getRoot());

        auth = FirebaseAuth.getInstance();
        db = FirebaseFirestore.getInstance();
        credentialManager = CredentialManager.create(this);

        binding.btnLogin.setOnClickListener(v -> tryLogin());

        binding.btnGoogle.setOnClickListener(v -> signInWithGoogle());

        binding.textGoSignUp.setOnClickListener(v ->
                startActivity(new Intent(this, SignUpActivity.class)));
    }

    private void tryLogin() {
        String email = Texts.of(binding.editEmail).trim();
        String password = Texts.of(binding.editPassword);

        binding.inputEmail.setError(null);
        binding.inputPassword.setError(null);

        if (email.isEmpty()) {
            binding.inputEmail.setError("이메일을 입력해 주세요");
            return;
        }
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.inputEmail.setError("이메일 형식이 아니에요");
            return;
        }
        if (password.isEmpty()) {
            binding.inputPassword.setError("비밀번호를 입력해 주세요");
            return;
        }

        setLoading(true);
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    Log.d("Gyaut", "로그인: " + email);
                    goCourseList();
                })
                .addOnFailureListener(e -> {
                    setLoading(false);
                    Toast.makeText(this, errorMessage(e), Toast.LENGTH_LONG).show();
                });
    }

    // 기기의 구글 계정 고르기
    private void signInWithGoogle() {
        GetGoogleIdOption googleIdOption = new GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setServerClientId(getString(R.string.default_web_client_id))
                .build();

        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build();

        setLoading(true);
        credentialManager.getCredentialAsync(
                this,
                request,
                new CancellationSignal(),
                ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<>() {
                    @Override
                    public void onResult(GetCredentialResponse result) {
                        handleGoogleCredential(result.getCredential());
                    }

                    @Override
                    public void onError(GetCredentialException e) {
                        setLoading(false);
                        if (e instanceof GetCredentialCancellationException) {
                            return;
                        }
                        String message = (e instanceof NoCredentialException)
                                ? "이 기기에 로그인된 구글 계정이 없어요"
                                : "구글 로그인에 실패했어요";
                        Toast.makeText(LoginActivity.this, message, Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void handleGoogleCredential(Credential credential) {
        GoogleIdTokenCredential googleCredential = GoogleIdTokenCredential.createFrom(credential.getData());
        AuthCredential firebaseCredential = GoogleAuthProvider.getCredential(googleCredential.getIdToken(), null);

        auth.signInWithCredential(firebaseCredential)
                .addOnSuccessListener(result -> checkUserDoc(result.getUser()))
                .addOnFailureListener(e -> {
                    setLoading(false);
                    String message = (e instanceof FirebaseNetworkException)
                            ? "인터넷 연결을 확인해 주세요"
                            : "구글 로그인에 실패했어요";
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                });
    }

    // 처음 들어온 사람이면 역할부터 묻기
    private void checkUserDoc(FirebaseUser user) {
        db.collection(FirestorePaths.USERS).document(user.getUid())
                .get()
                .addOnSuccessListener(doc -> {
                    if (doc.exists()) {
                        goCourseList();
                    } else {
                        askRole(user);
                    }
                })
                .addOnFailureListener(e -> {
                    undoGoogleLogin();
                    Toast.makeText(this, "구글 로그인에 실패했어요. 다시 시도해 주세요", Toast.LENGTH_LONG).show();
                });
    }

    private void askRole(FirebaseUser user) {
        DialogSelectRoleBinding roleBinding = DialogSelectRoleBinding.inflate(getLayoutInflater());

        new MaterialAlertDialogBuilder(this)
                .setTitle("반가워요, " + user.getDisplayName() + " 님")
                .setMessage("학생인지 교수인지 골라 주세요")
                .setView(roleBinding.getRoot())
                .setPositiveButton("시작하기", (dialog, which) -> {
                    String role = roleBinding.toggleRole.getCheckedButtonId() == R.id.btnRoleProfessor
                            ? UserRole.PROFESSOR : UserRole.STUDENT;
                    saveUser(user, role);
                })
                .setNegativeButton("취소", (dialog, which) -> undoGoogleLogin())
                .setCancelable(false)
                .show();
    }

    private void saveUser(FirebaseUser user, String role) {
        Map<String, Object> data = new HashMap<>();
        data.put("name", user.getDisplayName());
        data.put("email", user.getEmail());
        data.put("role", role);

        db.collection(FirestorePaths.USERS).document(user.getUid())
                .set(data)
                .addOnSuccessListener(unused -> goCourseList())
                .addOnFailureListener(e -> {
                    undoGoogleLogin();
                    Toast.makeText(this, "정보 저장에 실패했어요. 다시 시도해 주세요", Toast.LENGTH_LONG).show();
                });
    }

    // 역할 저장까지 못 끝냈으면 로그인 취소
    private void undoGoogleLogin() {
        auth.signOut();
        setLoading(false);
    }

    private void goCourseList() {
        startActivity(new Intent(this, CourseListActivity.class));
        finish();
    }

    private void setLoading(boolean loading) {
        binding.btnLogin.setEnabled(!loading);
        binding.btnGoogle.setEnabled(!loading);
        binding.btnLogin.setText(loading ? "로그인 중..." : "로그인");
    }

    private String errorMessage(Exception e) {
        if (e instanceof FirebaseAuthInvalidCredentialsException
                || e instanceof FirebaseAuthInvalidUserException) {
            return "이메일 또는 비밀번호가 맞지 않아요";
        }
        if (e instanceof FirebaseNetworkException) {
            return "인터넷 연결을 확인해 주세요";
        }
        if (e instanceof FirebaseTooManyRequestsException) {
            return "시도가 너무 많아요. 잠시 후 다시 해 주세요";
        }
        return "로그인에 실패했어요";
    }
}
