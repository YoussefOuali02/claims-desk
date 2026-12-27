FROM mcr.microsoft.com/dotnet/sdk:11.0 AS build
WORKDIR /src
# Packages first, so code changes do not download them again.
COPY src/PolicyService/PolicyService.csproj .
RUN dotnet restore
COPY src/PolicyService/ .
RUN dotnet publish -c Release -o /app --no-restore

FROM mcr.microsoft.com/dotnet/aspnet:11.0
WORKDIR /app
COPY --from=build /app .
USER app
EXPOSE 8080
ENTRYPOINT ["dotnet", "PolicyService.dll"]
