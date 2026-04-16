import os
import pandas as pd
from sklearn.model_selection import train_test_split, cross_val_score
from sklearn.linear_model import LinearRegression, Ridge, Lasso
from sklearn.ensemble import RandomForestRegressor, GradientBoostingRegressor
from sklearn.svm import SVR
from sklearn.preprocessing import PolynomialFeatures
from sklearn.pipeline import make_pipeline
from sklearn.metrics import mean_squared_error, r2_score


file_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "results.csv")
data = pd.read_csv(file_path)
data['CPUUtilization'] = pd.to_numeric(data['CPUUtilization'], errors='coerce')


data = data[data['CPUUtilization'] >= 10]


X = data.drop(['CPUUtilization', 'TimeToProcess'], axis=1)
y_cpu = data['CPUUtilization']
y_time = data['TimeToProcess']


X_train, X_test, y_train_cpu, y_test_cpu = train_test_split(X, y_cpu, test_size=0.2, random_state=42)
_, _, y_train_time, y_test_time = train_test_split(X, y_time, test_size=0.2, random_state=42)


lr_model = LinearRegression()
lr_model.fit(X_train, y_train_cpu)
y_pred_cpu_lr = lr_model.predict(X_test)
mse_cpu_lr = mean_squared_error(y_test_cpu, y_pred_cpu_lr)
r2_cpu_lr = r2_score(y_test_cpu, y_pred_cpu_lr)


ridge_model = Ridge()
ridge_model.fit(X_train, y_train_cpu)
y_pred_cpu_ridge = ridge_model.predict(X_test)
mse_cpu_ridge = mean_squared_error(y_test_cpu, y_pred_cpu_ridge)
r2_cpu_ridge = r2_score(y_test_cpu, y_pred_cpu_ridge)


lasso_model = Lasso()
lasso_model.fit(X_train, y_train_cpu)
y_pred_cpu_lasso = lasso_model.predict(X_test)
mse_cpu_lasso = mean_squared_error(y_test_cpu, y_pred_cpu_lasso)
r2_cpu_lasso = r2_score(y_test_cpu, y_pred_cpu_lasso)


poly_model = make_pipeline(PolynomialFeatures(degree=2), LinearRegression())
poly_model.fit(X_train, y_train_cpu)
y_pred_cpu_poly = poly_model.predict(X_test)
mse_cpu_poly = mean_squared_error(y_test_cpu, y_pred_cpu_poly)
r2_cpu_poly = r2_score(y_test_cpu, y_pred_cpu_poly)

rf_model = RandomForestRegressor(random_state=42)
rf_model.fit(X_train, y_train_cpu)
y_pred_cpu_rf = rf_model.predict(X_test)
mse_cpu_rf = mean_squared_error(y_test_cpu, y_pred_cpu_rf)
r2_cpu_rf = r2_score(y_test_cpu, y_pred_cpu_rf)


gb_model = GradientBoostingRegressor(random_state=42)
gb_model.fit(X_train, y_train_cpu)
y_pred_cpu_gb = gb_model.predict(X_test)
mse_cpu_gb = mean_squared_error(y_test_cpu, y_pred_cpu_gb)
r2_cpu_gb = r2_score(y_test_cpu, y_pred_cpu_gb)


svr_model = SVR()
svr_model.fit(X_train, y_train_cpu)
y_pred_cpu_svr = svr_model.predict(X_test)
mse_cpu_svr = mean_squared_error(y_test_cpu, y_pred_cpu_svr)
r2_cpu_svr = r2_score(y_test_cpu, y_pred_cpu_svr)


print("Linear Regression:")
print("CPUUtilization - Mean Squared Error:", mse_cpu_lr)
print("CPUUtilization - R^2 Score:", r2_cpu_lr)

print("\nRidge Regression:")
print("CPUUtilization - Mean Squared Error:", mse_cpu_ridge)
print("CPUUtilization - R^2 Score:", r2_cpu_ridge)

print("\nLasso Regression:")
print("CPUUtilization - Mean Squared Error:", mse_cpu_lasso)
print("CPUUtilization - R^2 Score:", r2_cpu_lasso)

print("\nPolynomial Regression:")
print("CPUUtilization - Mean Squared Error:", mse_cpu_poly)
print("CPUUtilization - R^2 Score:", r2_cpu_poly)

print("\nRandom Forest Regression:")
print("CPUUtilization - Mean Squared Error:", mse_cpu_rf)
print("CPUUtilization - R^2 Score:", r2_cpu_rf)

print("\nGradient Boosting Regression:")
print("CPUUtilization - Mean Squared Error:", mse_cpu_gb)
print("CPUUtilization - R^2 Score:", r2_cpu_gb)

print("\nSupport Vector Regression (SVR):")
print("CPUUtilization - Mean Squared Error:", mse_cpu_svr)
print("CPUUtilization - R^2 Score:", r2_cpu_svr)
