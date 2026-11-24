function New-ExperimentFixtureSql([string]$PasswordHash) {
  if ($PasswordHash -notmatch '^\$2[aby]\$\d\d\$[./A-Za-z0-9]{53}$') { throw 'Invalid password hash' }
  $sql = [Collections.Generic.List[string]]::new()
  $sql.Add('START TRANSACTION;')
  foreach ($pair in @(@(1,'ADMIN'),@(2,'STUDENT'),@(3,'CLUB_MANAGER'),@(4,'ADMIN'))) {
    $username=if ($pair[0] -eq 4) {'exp_ADMIN4'} else {"exp_$($pair[1])"}
    $sql.Add("INSERT INTO app_user(user_id,username,password_hash,role_code) VALUES ($($pair[0]),'$username','$PasswordHash','$($pair[1])');")
  }
  for ($i=1; $i -le 3; $i++) { $sql.Add("INSERT INTO club(club_id,name) VALUES ($i,'Experiment club $i');") }
  $sql.Add('INSERT INTO club_organizer(user_id,club_id) VALUES (3,1);')
  $states = @('PENDING_REVIEW','REJECTED','PUBLISHED','CANCELLED')
  $eventIds=@(1..15)+@(0..14 | ForEach-Object { [long]9007199254740993+$_ })
  for ($i=1; $i -le 30; $i++) {
    $state=$states[($i-1)%4]; $club=1+(($i-1)%3); $action=if ($i%2) {'APPROVE'} else {'REJECT'}
    $eventId=$eventIds[$i-1]; $reviewId=if ($i -le 15) {[long](200+$i)} else {[long]9007199254741093+$i-16}
    $reviewEventId=$eventIds[2*[int][Math]::Floor(($i-1)/2)]; $actor=if ($i%2) {1} else {4}
    $sql.Add("INSERT INTO club_event(event_id,club_id,lifecycle,deadline,capacity,title,content,location,starts_at,created_at) VALUES ($eventId,$club,'$state','2030-01-01 00:00:00.000',20,'Experiment event $i','Fixture','Fixture','2030-02-01 00:00:00.123','2026-01-01 00:00:00.000');")
    $sql.Add("INSERT INTO event_review_history(review_id,event_id,actor_user_id,reviewed_at,action,opinion,snapshot) VALUES ($reviewId,$reviewEventId,$actor,'2026-01-01 00:00:00.123','$action','Opinion $i','PRIVATE_SNAPSHOT');")
  }
  $sql.Add('COMMIT;')
  return $sql -join "`n"
}
